package com.pocketmedia.tool.engine

import android.graphics.Bitmap
import com.pocketmedia.tool.model.RawInfo
import org.json.JSONObject

object RawNative {

    val isLoaded: Boolean =
        try {
            System.loadLibrary("pocketraw")
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        }

    external fun nativeGetVersion(): String

    @Synchronized external fun nativeInspect(inputPath: String): String

    @Synchronized
    external fun nativeExtractEmbeddedJpeg(
        inputPath: String,
        outputPath: String,
        minWidth: Int,
    ): Int

    @Synchronized
    external fun nativeDecodeToBitmap(
        inputPath: String,
        useAutoEnhance: Boolean,
        useHalfSize: Boolean,
        useCameraWb: Boolean,
        outError: IntArray,
        cameraMeter: IntArray? = null,
        exposureTenths: Int = 0,
    ): Bitmap?

    external fun nativeExposure(bitmap: Bitmap, tenths: Int, rawPreview: Boolean): Boolean

    external fun nativeGrade(bitmap: Bitmap, table: FloatArray, size: Int, strength: Int): Boolean

    external fun nativeErrorMessage(code: Int): String

    fun version(): String {
        return if (isLoaded) runCatching { nativeGetVersion() }.getOrDefault("unavailable")
        else "未加载"
    }

    fun inspect(inputPath: String): RawInfo {
        if (!isLoaded) return RawInfo(ok = false, error = "RAW 原生库未加载")
        return try {
            val json = JSONObject(nativeInspect(inputPath))
            if (!json.optBoolean("ok", false)) {
                RawInfo(ok = false, error = json.optString("error", "无法解析 RAW 文件"))
            } else {
                RawInfo(
                    ok = true,
                    make = json.optString("make"),
                    model = json.optString("model"),
                    width = json.optInt("width"),
                    height = json.optInt("height"),
                    thumbWidth = json.optInt("thumbWidth"),
                    thumbHeight = json.optInt("thumbHeight"),
                    thumbIsJpeg = json.optBoolean("thumbIsJpeg"),
                )
            }
        } catch (e: Exception) {
            RawInfo(ok = false, error = e.message ?: "RAW 信息读取失败")
        }
    }

    fun errorMessage(code: Int): String {
        if (!isLoaded) return "RAW 原生库未加载"
        return runCatching { nativeErrorMessage(code) }.getOrDefault("错误码 $code")
    }
}
