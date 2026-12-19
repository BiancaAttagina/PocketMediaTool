#include <android/bitmap.h>
#include <android/log.h>
#include <jni.h>
#include <libraw/libraw.h>

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <memory>
#include <string>

#define LOG_TAG "PocketRaw"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

std::string jstringToUtf8(JNIEnv* env, jstring value) {
    if (!value) return {};
    const char* chars = env->GetStringUTFChars(value, nullptr);
    if (!chars) return {};
    std::string result(chars);
    env->ReleaseStringUTFChars(value, chars);
    return result;
}

// Linear-light exposure before 8-bit output. Use the embedded JPEG only as a
// meter: colour, texture and resolution still come from the RAW mosaic.
// A gradual shoulder keeps detail above diffuse white. Its inverse lets
// the cached preview use the same exposure scale without repeated demosaicing.
constexpr float knee = 0.68f;
float shoulder(float x) {
    if (x <= knee)
        return x;
    const float t = 1.f + (x - knee) / (2.f * (1.f - knee));
    return 1.f - (1.f - knee) / (t * t);
}

float undoShoulder(float x) {
    if (x <= knee)
        return x;
    const float t = std::sqrt((1.f - knee) / std::max(.001f, 1.f - x));
    return knee + 2.f * (1.f - knee) * (t - 1.f);
}

float evGain(int tenths) {
    return std::exp2(std::clamp(tenths, -30, 30) / 10.f);
}

struct Metering {
    float gain = 1.f;
    float pivot = .18f;
    float contrast = 1.f;
};

Metering meter(const libraw_data_t &data, const jint camera[3]) {
    constexpr int bins = 4096;
    uint32_t hist[bins] = {};
    const size_t total = size_t(data.sizes.width) * data.sizes.height;
    const size_t step = std::max<size_t>(1, total / 160000);
    uint32_t n = 0;
    for (size_t i = 0; i < total; i += step) {
        const auto p = data.image[i];
        const int y = (871 * p[0] + 2929 * p[1] + 296 * p[2]) >> 16;
        ++hist[y];
        ++n;
    }
    if (!n)
        return {};
    auto percentile = [&](float fraction) {
        uint32_t sum = 0;
        for (int i = 0; i < bins; ++i) {
            sum += hist[i];
            if (sum >= n * fraction)
                return (i + .5f) / bins;
        }
        return 1.f;
    };
    // Fit a bounded power curve in log light using the 30th, 50th and 70th
    // percentiles. Do not expand the contrast of nearly uniform subjects.
    float sumSource = 0, sumTarget = 0, sumProduct = 0, sumSquare = 0;
    int count = 0;
    for (int j = 0; j < 3; ++j) {
        const float target = camera[j] / 65535.f;
        const float source = percentile(.3f + j * .2f);
        if (target < .003f || target > .95f || source < .001f || source > .98f)
            continue;
        const float x = std::log2(source);
        const float y = std::log2(undoShoulder(target));
        sumSource += x;
        sumTarget += y;
        sumProduct += x * y;
        sumSquare += x * x;
        ++count;
    }
    if (count >= 2) {
        const float mean = sumSource / count;
        const float variance = sumSquare / count - mean * mean;
        const float gain = std::exp2(std::clamp(sumTarget / count - mean, -2.f, 3.f));
        float contrast = 1.f;
        if (count == 3 && variance > .08f) {
            const float slope = (sumProduct / count - mean * sumTarget / count) / variance;
            contrast = std::clamp(slope, .85f, 1.36f);
        }
        return {gain, std::exp2(mean), contrast};
    }
    // Missing or unusable thumbnail: expose for the bright end of the scene.
    return {std::clamp(1.f / percentile(.995f), 1.f, 4.f)};
}

void exposeRaw(libraw_data_t &data, Metering exposure, int tenths) {
    const float gain = exposure.gain * evGain(tenths);
    auto curve = std::make_unique<uint16_t[]>(65536);
    for (int i = 0; i < 65536; ++i) {
        const float linear = i / 65535.f;
        const float ratio = std::clamp(linear / exposure.pivot, .10f, 4.f);
        const float adjusted = linear * gain * std::pow(ratio, exposure.contrast - 1.f);
        curve[i] = uint16_t(std::lround(65535.f * shoulder(adjusted)));
    }
    const size_t total = size_t(data.sizes.width) * data.sizes.height;
    for (size_t i = 0; i < total; ++i)
        for (int c = 0; c < 3; ++c)
            data.image[i][c] = curve[data.image[i][c]];
}

jobject createArgbBitmap(JNIEnv* env, int width, int height) {
    jclass bitmapClass = env->FindClass("android/graphics/Bitmap");
    jclass configClass = env->FindClass("android/graphics/Bitmap$Config");
    if (!bitmapClass || !configClass) return nullptr;

    jfieldID argbField = env->GetStaticFieldID(
        configClass,
        "ARGB_8888",
        "Landroid/graphics/Bitmap$Config;"
    );
    if (!argbField) return nullptr;
    jobject configObj = env->GetStaticObjectField(configClass, argbField);
    if (!configObj) return nullptr;

    jmethodID createMethod = env->GetStaticMethodID(
        bitmapClass,
        "createBitmap",
        "(IILandroid/graphics/Bitmap$Config;)Landroid/graphics/Bitmap;"
    );
    if (!createMethod) return nullptr;

    return env->CallStaticObjectMethod(bitmapClass, createMethod, width, height, configObj);
}

void writeErrorResult(JNIEnv* env, jintArray outError, jint code) {
    if (!outError) return;
    if (env->GetArrayLength(outError) >= 1) {
        env->SetIntArrayRegion(outError, 0, 1, &code);
    }
}

std::string jsonEscape(const std::string& input) {
    std::string out;
    out.reserve(input.size() + 8);
    for (char c : input) {
        if (c == '\\' || c == '"') {
            out.push_back('\\');
            out.push_back(c);
        } else if (static_cast<unsigned char>(c) < 0x20) {
            out.push_back(' ');
        } else {
            out.push_back(c);
        }
    }
    return out;
}

} // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_com_pocketmedia_tool_engine_RawNative_nativeGetVersion(
    JNIEnv* env,
    jobject /* thiz */
) {
    return env->NewStringUTF(LibRaw::version());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_pocketmedia_tool_engine_RawNative_nativeInspect(
    JNIEnv* env,
    jobject /* thiz */,
    jstring inputPathJ
) {
    const std::string path = jstringToUtf8(env, inputPathJ);
    auto raw = std::make_unique<LibRaw>();
    int ret = raw->open_file(path.c_str());
    if (ret != LIBRAW_SUCCESS) {
        std::string err = "{\"ok\":false,\"code\":" + std::to_string(ret) +
                          ",\"error\":\"" + jsonEscape(libraw_strerror(ret)) + "\"}";
        raw->recycle();
        return env->NewStringUTF(err.c_str());
    }

    char buf[1024];
    std::snprintf(
        buf,
        sizeof(buf),
        "{\"ok\":true,\"make\":\"%s\",\"model\":\"%s\",\"width\":%d,\"height\":%d,"
        "\"rawWidth\":%d,\"rawHeight\":%d,\"thumbWidth\":%d,\"thumbHeight\":%d,"
        "\"thumbIsJpeg\":%s,\"flip\":%d,\"iso\":%.0f,\"shutter\":%.6f,\"aperture\":%.2f,\"focal\":%.1f}",
        jsonEscape(raw->imgdata.idata.make).c_str(),
        jsonEscape(raw->imgdata.idata.model).c_str(),
        raw->imgdata.sizes.iwidth,
        raw->imgdata.sizes.iheight,
        raw->imgdata.sizes.raw_width,
        raw->imgdata.sizes.raw_height,
        raw->imgdata.thumbnail.twidth,
        raw->imgdata.thumbnail.theight,
        (raw->imgdata.thumbnail.tformat == LIBRAW_THUMBNAIL_JPEG) ? "true" : "false",
        raw->imgdata.sizes.flip,
        raw->imgdata.other.iso_speed,
        raw->imgdata.other.shutter,
        raw->imgdata.other.aperture,
        raw->imgdata.other.focal_len
    );
    raw->recycle();
    return env->NewStringUTF(buf);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_pocketmedia_tool_engine_RawNative_nativeExtractEmbeddedJpeg(
    JNIEnv* env,
    jobject /* thiz */,
    jstring inputPathJ,
    jstring outputPathJ,
    jint minWidth
) {
    const std::string inputPath = jstringToUtf8(env, inputPathJ);
    const std::string outputPath = jstringToUtf8(env, outputPathJ);

    auto raw = std::make_unique<LibRaw>();
    int ret = raw->open_file(inputPath.c_str());
    if (ret != LIBRAW_SUCCESS) {
        raw->recycle();
        return ret;
    }

    ret = raw->unpack_thumb();
    if (ret != LIBRAW_SUCCESS) {
        raw->recycle();
        return ret;
    }

    int memErr = 0;
    libraw_processed_image_t* thumb = raw->dcraw_make_mem_thumb(&memErr);
    if (!thumb || memErr != LIBRAW_SUCCESS) {
        if (thumb) LibRaw::dcraw_clear_mem(thumb);
        raw->recycle();
        return memErr != 0 ? memErr : -1001;
    }

    if (thumb->type != LIBRAW_IMAGE_JPEG) {
        LibRaw::dcraw_clear_mem(thumb);
        raw->recycle();
        return -1002; // 非 JPEG 预览图
    }

    if (minWidth > 0 && thumb->width > 0 && thumb->width < minWidth) {
        LibRaw::dcraw_clear_mem(thumb);
        raw->recycle();
        return -1003; // 预览图尺寸太小
    }

    FILE* fp = std::fopen(outputPath.c_str(), "wb");
    if (!fp) {
        LibRaw::dcraw_clear_mem(thumb);
        raw->recycle();
        return -1004;
    }

    const size_t written = std::fwrite(thumb->data, 1, thumb->data_size, fp);
    std::fclose(fp);
    const bool ok = (written == thumb->data_size);

    LibRaw::dcraw_clear_mem(thumb);
    raw->recycle();
    return ok ? 0 : -1005;
}

extern "C" JNIEXPORT jobject JNICALL Java_com_pocketmedia_tool_engine_RawNative_nativeDecodeToBitmap(
    JNIEnv *env, jobject /* thiz */, jstring inputPathJ, jboolean useAutoEnhance, jboolean useHalfSize,
    jboolean useCameraWb, jintArray outError, jintArray cameraMeter, jint exposureTenths) {
    const std::string inputPath = jstringToUtf8(env, inputPathJ);
    auto raw = std::make_unique<LibRaw>();

    int ret = raw->open_file(inputPath.c_str());
    if (ret != LIBRAW_SUCCESS) {
        LOGE("open_file failed: %d (%s)", ret, libraw_strerror(ret));
        writeErrorResult(env, outError, ret);
        raw->recycle();
        return nullptr;
    }

    ret = raw->unpack();
    if (ret != LIBRAW_SUCCESS) {
        LOGE("unpack failed: %d (%s)", ret, libraw_strerror(ret));
        writeErrorResult(env, outError, ret);
        raw->recycle();
        return nullptr;
    }

    auto &p = raw->imgdata.params;
    p.output_bps = 8;
    p.output_color = 1; // sRGB
    p.use_camera_matrix = 1;
    p.use_camera_wb = useCameraWb ? 1 : 0;
    p.use_auto_wb = useCameraWb ? 0 : 1;
    p.half_size = useHalfSize ? 1 : 0;
    p.user_qual = useHalfSize ? 0 : 3; // AHD 高质量去马赛克
    p.highlight = 2;                   // 柔和混合高光恢复
    p.no_auto_bright = 1;              // never re-normalize after metering or manual EV
    p.gamm[0] = 1.0 / 2.4;
    p.gamm[1] = 12.92;
    p.user_flip = -1; // 自动按传感器方向旋正像素

    ret = raw->dcraw_process();
    if (ret != LIBRAW_SUCCESS) {
        LOGE("dcraw_process failed: %d (%s)", ret, libraw_strerror(ret));
        writeErrorResult(env, outError, ret);
        raw->recycle();
        return nullptr;
    }

    jint camera[3] = {};
    if (cameraMeter && env->GetArrayLength(cameraMeter) == 3)
        env->GetIntArrayRegion(cameraMeter, 0, 3, camera);
    if (!raw->imgdata.image || raw->imgdata.idata.colors != 3) {
        writeErrorResult(env, outError, -1010);
        return nullptr;
    }
    const auto metering = useAutoEnhance ? meter(raw->imgdata, camera) : Metering{};
    exposeRaw(raw->imgdata, metering, exposureTenths);

    int memErr = 0;
    libraw_processed_image_t *img = raw->dcraw_make_mem_image(&memErr);
    if (!img || memErr != LIBRAW_SUCCESS || img->type != LIBRAW_IMAGE_BITMAP || img->colors != 3 ||
        img->bits != 8) {
        LOGE("dcraw_make_mem_image failed: %d", memErr);
        if (img)
            LibRaw::dcraw_clear_mem(img);
        writeErrorResult(env, outError, memErr != 0 ? memErr : -1010);
        raw->recycle();
        return nullptr;
    }

    const int width = img->width;
    const int height = img->height;
    LOGI("Decoded RAW %dx%d (half=%d, enhance=%d, camWb=%d)", width, height, useHalfSize ? 1 : 0,
         useAutoEnhance ? 1 : 0, useCameraWb ? 1 : 0);

    jobject bitmap = createArgbBitmap(env, width, height);
    if (!bitmap) {
        LibRaw::dcraw_clear_mem(img);
        writeErrorResult(env, outError, -1011);
        raw->recycle();
        return nullptr;
    }

    void *pixels = nullptr;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS || !pixels) {
        LibRaw::dcraw_clear_mem(img);
        writeErrorResult(env, outError, -1012);
        raw->recycle();
        return nullptr;
    }

    AndroidBitmapInfo info;
    AndroidBitmap_getInfo(env, bitmap, &info);

    const uint8_t *srcBase = img->data;
    uint8_t *dstBase = static_cast<uint8_t *>(pixels);

    for (int y = 0; y < height; ++y) {
        const uint8_t *srcRow = srcBase + static_cast<size_t>(y) * width * 3;
        uint8_t *dstRow = dstBase + static_cast<size_t>(y) * info.stride;
        for (int x = 0; x < width; ++x) {
            dstRow[x * 4 + 0] = srcRow[x * 3 + 0];
            dstRow[x * 4 + 1] = srcRow[x * 3 + 1];
            dstRow[x * 4 + 2] = srcRow[x * 3 + 2];
            dstRow[x * 4 + 3] = 255;
        }
    }

    AndroidBitmap_unlockPixels(env, bitmap);
    LibRaw::dcraw_clear_mem(img);
    raw->recycle();

    writeErrorResult(env, outError, 0);
    return bitmap;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_pocketmedia_tool_engine_RawNative_nativeErrorMessage(
    JNIEnv* env,
    jobject /* thiz */,
    jint code
) {
    switch (code) {
        case -1001: return env->NewStringUTF("无法读取内嵌预览图");
        case -1002: return env->NewStringUTF("内嵌预览图不是 JPEG 格式");
        case -1003: return env->NewStringUTF("内嵌预览图分辨率过小");
        case -1004: return env->NewStringUTF("无法创建预览输出文件");
        case -1005: return env->NewStringUTF("写入预览文件失败");
        case -1010: return env->NewStringUTF("RAW 像素导出失败");
        case -1011: return env->NewStringUTF("内存不足，请尝试开启半尺寸快速模式");
        case -1012: return env->NewStringUTF("无法锁定 Bitmap 像素缓冲");
        default: return env->NewStringUTF(libraw_strerror(code));
    }
}

// Display-referred RGB cube, red fastest. The input bitmap is an opaque RAW render.
extern "C" JNIEXPORT jboolean JNICALL
Java_com_pocketmedia_tool_engine_RawNative_nativeGrade(
    JNIEnv* env, jobject, jobject bitmap, jfloatArray table, jint n, jint strength) {
    AndroidBitmapInfo info{};
    if (!bitmap || !table || n < 2 || n > 65 || strength < 0 || strength > 100 ||
        env->GetArrayLength(table) != n*n*n*3 ||
        AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS ||
        info.format != ANDROID_BITMAP_FORMAT_RGBA_8888) return JNI_FALSE;
    auto data = env->GetFloatArrayElements(table, nullptr);
    if (!data) return JNI_FALSE;
    void* ptr = nullptr;
    if (AndroidBitmap_lockPixels(env, bitmap, &ptr) != ANDROID_BITMAP_RESULT_SUCCESS) {
        env->ReleaseFloatArrayElements(table, data, JNI_ABORT);
        return JNI_FALSE;
    }
    int idx[256];
    float frac[256];
    for (int i = 0; i < 256; i++) {
        const float value = float(i*(n-1)) / 255.f;
        idx[i] = std::min(int(value), n-2);
        frac[i] = value - idx[i];
    }
    const float amount = strength * .01f;
    const int dy = 3*n, dz = dy*n;
    auto mix = [](float a, float b, float f) { return a + (b-a)*f; };
    for (uint32_t y = 0; y < info.height; y++) {
        auto pixel = static_cast<uint8_t*>(ptr) + size_t(y)*info.stride;
        for (uint32_t x = 0; x < info.width; x++, pixel += 4) {
            const auto base = data + idx[pixel[0]]*3 + idx[pixel[1]]*dy + idx[pixel[2]]*dz;
            const float r = frac[pixel[0]], g = frac[pixel[1]], b = frac[pixel[2]];
            for (int c = 0; c < 3; c++) {
                auto plane = [&](const float* p) {
                    return mix(mix(p[0],p[3],r),mix(p[dy],p[dy+3],r),g);
                };
                const float v = mix(plane(base+c),plane(base+c+dz),b);
                pixel[c] = uint8_t(std::clamp(mix(pixel[c], v*255.f, amount),0.f,255.f)+.5f);
            }
        }
    }
    AndroidBitmap_unlockPixels(env, bitmap);
    env->ReleaseFloatArrayElements(table, data, JNI_ABORT);
    return JNI_TRUE;
}

// Fast preview adjustment from the cached 0 EV render. Full exports work on
// the 16-bit buffer above. A platform fallback already has its own tone curve.
extern "C" JNIEXPORT jboolean JNICALL
Java_com_pocketmedia_tool_engine_RawNative_nativeExposure(JNIEnv *env, jobject, jobject bitmap, jint tenths,
                                                          jboolean rawPreview) {
    AndroidBitmapInfo info{};
    if (!bitmap || AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS ||
        info.format != ANDROID_BITMAP_FORMAT_RGBA_8888)
        return JNI_FALSE;
    if (!tenths)
        return JNI_TRUE;
    uint8_t lut[256];
    const float factor = evGain(tenths);
    for (int i = 0; i < 256; ++i) {
        const float s = i / 255.f;
        const float linear = s <= .04045f ? s / 12.92f : std::pow((s + .055f) / 1.055f, 2.4f);
        const float v = rawPreview ? shoulder(undoShoulder(linear) * factor) : std::min(linear * factor, 1.f);
        const float out = v <= .0031308f ? v * 12.92f : 1.055f * std::pow(v, 1.f / 2.4f) - .055f;
        lut[i] = uint8_t(std::lround(out * 255.f));
    }
    void *pixels = nullptr;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS)
        return JNI_FALSE;
    for (uint32_t y = 0; y < info.height; ++y) {
        auto p = static_cast<uint8_t *>(pixels) + size_t(y) * info.stride;
        for (uint32_t x = 0; x < info.width; ++x, p += 4)
            for (int c = 0; c < 3; ++c)
                p[c] = lut[p[c]];
    }
    AndroidBitmap_unlockPixels(env, bitmap);
    return JNI_TRUE;
}
