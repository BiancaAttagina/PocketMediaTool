package com.pocketmedia.tool.engine

import androidx.exifinterface.media.ExifInterface
import java.io.File

object ExifHelper {

    private val COMMON_TAGS =
        listOf(
            ExifInterface.TAG_MAKE,
            ExifInterface.TAG_MODEL,
            ExifInterface.TAG_SOFTWARE,
            ExifInterface.TAG_ARTIST,
            ExifInterface.TAG_COPYRIGHT,
            ExifInterface.TAG_DATETIME,
            ExifInterface.TAG_DATETIME_ORIGINAL,
            ExifInterface.TAG_DATETIME_DIGITIZED,
            ExifInterface.TAG_SUBSEC_TIME,
            ExifInterface.TAG_SUBSEC_TIME_ORIGINAL,
            ExifInterface.TAG_SUBSEC_TIME_DIGITIZED,
            ExifInterface.TAG_OFFSET_TIME,
            ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
            ExifInterface.TAG_OFFSET_TIME_DIGITIZED,
            ExifInterface.TAG_EXPOSURE_TIME,
            ExifInterface.TAG_F_NUMBER,
            ExifInterface.TAG_EXPOSURE_PROGRAM,
            ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
            ExifInterface.TAG_EXPOSURE_BIAS_VALUE,
            ExifInterface.TAG_MAX_APERTURE_VALUE,
            ExifInterface.TAG_METERING_MODE,
            ExifInterface.TAG_FLASH,
            ExifInterface.TAG_FOCAL_LENGTH,
            ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
            ExifInterface.TAG_WHITE_BALANCE,
            ExifInterface.TAG_LENS_MAKE,
            ExifInterface.TAG_LENS_MODEL,
            ExifInterface.TAG_LENS_SPECIFICATION,
        )

    private val GPS_TAGS =
        listOf(
            ExifInterface.TAG_GPS_LATITUDE,
            ExifInterface.TAG_GPS_LATITUDE_REF,
            ExifInterface.TAG_GPS_LONGITUDE,
            ExifInterface.TAG_GPS_LONGITUDE_REF,
            ExifInterface.TAG_GPS_ALTITUDE,
            ExifInterface.TAG_GPS_ALTITUDE_REF,
            ExifInterface.TAG_GPS_DATESTAMP,
            ExifInterface.TAG_GPS_TIMESTAMP,
        )

    fun readOrientation(file: File): Int {
        return runCatching {
                ExifInterface(file.absolutePath)
                    .getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL,
                    )
            }
            .getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    }

    /**
     * 将原图/原 RAW 的 EXIF 元数据复制到输出图片（仅对支持 EXIF 的 JPEG/WebP 生效）。 输出像素已旋正，因此强制将方向写回 ORIENTATION_NORMAL。
     */
    fun copyMetadata(
        sourceFile: File,
        destFile: File,
        keepGps: Boolean,
        newWidth: Int,
        newHeight: Int,
    ) {
        runCatching {
            val src = ExifInterface(sourceFile.absolutePath)
            val dst = ExifInterface(destFile.absolutePath)
            for (tag in COMMON_TAGS) {
                val value = src.getAttribute(tag)
                if (!value.isNullOrBlank()) {
                    dst.setAttribute(tag, value)
                }
            }
            if (keepGps) {
                for (tag in GPS_TAGS) {
                    val value = src.getAttribute(tag)
                    if (!value.isNullOrBlank()) {
                        dst.setAttribute(tag, value)
                    }
                }
            }
            dst.setAttribute(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL.toString(),
            )
            if (newWidth > 0)
                dst.setAttribute(ExifInterface.TAG_PIXEL_X_DIMENSION, newWidth.toString())
            if (newHeight > 0)
                dst.setAttribute(ExifInterface.TAG_PIXEL_Y_DIMENSION, newHeight.toString())
            dst.saveAttributes()
        }
    }
}
