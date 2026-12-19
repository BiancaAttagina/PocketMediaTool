package com.pocketmedia.tool.engine

import android.graphics.BitmapFactory
import java.io.File
import java.util.Locale
import kotlin.math.pow
import kotlin.math.roundToInt

internal fun evLabel(tenths: Int) =
    if (tenths == 0) "0 EV" else String.format(Locale.ROOT, "%+.1f EV", tenths / 10f)

private val linear =
    DoubleArray(256) {
        val v = it / 255.0
        if (v <= .04045) v / 12.92 else ((v + .055) / 1.055).pow(2.4)
    }

// Use sampled midtone quantiles without requiring matching pixel dimensions.
internal fun cameraMeter(raw: File, dir: File): IntArray? {
    val file = File(dir, "meter.jpg")
    try {
        if (RawNative.nativeExtractEmbeddedJpeg(raw.path, file.path, 0) != 0) return null
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, o)
        if (minOf(o.outWidth, o.outHeight) < 100) return null
        o.inJustDecodeBounds = false
        o.inSampleSize = 1
        while (maxOf(o.outWidth, o.outHeight) / o.inSampleSize > 400) o.inSampleSize *= 2
        val image = BitmapFactory.decodeFile(file.path, o) ?: return null
        val pixels = IntArray(image.width * image.height)
        try {
            image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
        } finally {
            image.recycle()
        }
        for (i in pixels.indices) {
            val c = pixels[i]
            pixels[i] =
                (65535 *
                        (.2126 * linear[(c ushr 16) and 255] +
                            .7152 * linear[(c ushr 8) and 255] +
                            .0722 * linear[c and 255]))
                    .roundToInt()
        }
        pixels.sort()
        return IntArray(3) { pixels[(3 + it * 2) * pixels.size / 10] }
    } catch (_: Exception) {
        return null
    } finally {
        file.delete()
    }
}
