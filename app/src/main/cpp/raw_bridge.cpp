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

// 温和的摄影风格 LUT：轻微黑/白点拉伸 + 柔和 S 曲线，解决纯 RAW 直出偏灰平的问题
void buildAutoToneLut(const uint8_t* rgb, uint32_t width, uint32_t height, uint8_t outLut[256]) {
    const uint64_t totalPixels = static_cast<uint64_t>(width) * static_cast<uint64_t>(height);
    if (totalPixels == 0) {
        for (int i = 0; i < 256; ++i) outLut[i] = static_cast<uint8_t>(i);
        return;
    }

    uint64_t hist[256] = {0};
    const uint64_t step = std::max<uint64_t>(1, totalPixels / 250000);
    uint64_t sampled = 0;
    for (uint64_t idx = 0; idx < totalPixels; idx += step) {
        const uint8_t* p = rgb + idx * 3;
        int lum = (77 * p[0] + 150 * p[1] + 29 * p[2]) >> 8;
        hist[std::clamp(lum, 0, 255)]++;
        sampled++;
    }

    const uint64_t lowTarget = sampled / 400;         // 0.25% 黑点保护
    const uint64_t highTarget = sampled - sampled / 200; // 99.5% 高光保护

    int low = 0;
    uint64_t acc = 0;
    while (low < 60 && acc + hist[low] < lowTarget) {
        acc += hist[low];
        low++;
    }

    int high = 255;
    acc = sampled;
    while (high > 190 && acc - hist[high] > highTarget) {
        acc -= hist[high];
        high--;
    }

    if (high <= low + 40) {
        low = 0;
        high = 255;
    }

    const float range = static_cast<float>(high - low);
    for (int i = 0; i < 256; ++i) {
        float x = (static_cast<float>(i) - static_cast<float>(low)) / range;
        x = std::clamp(x, 0.0f, 1.0f);
        // 轻微 S 曲线增强通透度（strength 0.35）
        float s = x * x * (3.0f - 2.0f * x);
        float blended = x * 0.65f + s * 0.35f;
        outLut[i] = static_cast<uint8_t>(std::clamp(static_cast<int>(std::lround(blended * 255.0f)), 0, 255));
    }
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

extern "C" JNIEXPORT jobject JNICALL
Java_com_pocketmedia_tool_engine_RawNative_nativeDecodeToBitmap(
    JNIEnv* env,
    jobject /* thiz */,
    jstring inputPathJ,
    jboolean useAutoEnhance,
    jboolean useHalfSize,
    jboolean useCameraWb,
    jintArray outError
) {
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

    auto& p = raw->imgdata.params;
    p.output_bps = 8;
    p.output_color = 1; // sRGB
    p.use_camera_matrix = 1;
    p.use_camera_wb = useCameraWb ? 1 : 0;
    p.use_auto_wb = useCameraWb ? 0 : 1;
    p.half_size = useHalfSize ? 1 : 0;
    p.user_qual = useHalfSize ? 0 : 3; // AHD 高质量去马赛克
    p.highlight = 2;                   // 柔和混合高光恢复
    p.no_auto_bright = useAutoEnhance ? 0 : 1;
    p.auto_bright_thr = 0.004f;        // 比默认更克制的高光裁切阈值
    p.gamm[0] = 1.0 / 2.222;
    p.gamm[1] = 4.5;
    p.user_flip = -1;                  // 自动按传感器方向旋正像素

    ret = raw->dcraw_process();
    if (ret != LIBRAW_SUCCESS) {
        LOGE("dcraw_process failed: %d (%s)", ret, libraw_strerror(ret));
        writeErrorResult(env, outError, ret);
        raw->recycle();
        return nullptr;
    }

    int memErr = 0;
    libraw_processed_image_t* img = raw->dcraw_make_mem_image(&memErr);
    if (!img || memErr != LIBRAW_SUCCESS || img->type != LIBRAW_IMAGE_BITMAP || img->colors != 3 || img->bits != 8) {
        LOGE("dcraw_make_mem_image failed: %d", memErr);
        if (img) LibRaw::dcraw_clear_mem(img);
        writeErrorResult(env, outError, memErr != 0 ? memErr : -1010);
        raw->recycle();
        return nullptr;
    }

    const int width = img->width;
    const int height = img->height;
    LOGI("Decoded RAW %dx%d (half=%d, enhance=%d, camWb=%d)",
         width, height, useHalfSize ? 1 : 0, useAutoEnhance ? 1 : 0, useCameraWb ? 1 : 0);

    jobject bitmap = createArgbBitmap(env, width, height);
    if (!bitmap) {
        LibRaw::dcraw_clear_mem(img);
        writeErrorResult(env, outError, -1011);
        raw->recycle();
        return nullptr;
    }

    void* pixels = nullptr;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS || !pixels) {
        LibRaw::dcraw_clear_mem(img);
        writeErrorResult(env, outError, -1012);
        raw->recycle();
        return nullptr;
    }

    AndroidBitmapInfo info;
    AndroidBitmap_getInfo(env, bitmap, &info);

    const uint8_t* srcBase = img->data;
    uint8_t* dstBase = static_cast<uint8_t*>(pixels);

    uint8_t lut[256];
    const bool applyLut = (useAutoEnhance == JNI_TRUE);
    if (applyLut) {
        buildAutoToneLut(srcBase, static_cast<uint32_t>(width), static_cast<uint32_t>(height), lut);
    }

    for (int y = 0; y < height; ++y) {
        const uint8_t* srcRow = srcBase + static_cast<size_t>(y) * width * 3;
        uint8_t* dstRow = dstBase + static_cast<size_t>(y) * info.stride;
        if (applyLut) {
            for (int x = 0; x < width; ++x) {
                dstRow[x * 4 + 0] = lut[srcRow[x * 3 + 0]];
                dstRow[x * 4 + 1] = lut[srcRow[x * 3 + 1]];
                dstRow[x * 4 + 2] = lut[srcRow[x * 3 + 2]];
                dstRow[x * 4 + 3] = 255;
            }
        } else {
            for (int x = 0; x < width; ++x) {
                dstRow[x * 4 + 0] = srcRow[x * 3 + 0];
                dstRow[x * 4 + 1] = srcRow[x * 3 + 1];
                dstRow[x * 4 + 2] = srcRow[x * 3 + 2];
                dstRow[x * 4 + 3] = 255;
            }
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
