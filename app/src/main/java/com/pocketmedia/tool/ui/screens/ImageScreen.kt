package com.pocketmedia.tool.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.*
import com.pocketmedia.tool.model.*
import com.pocketmedia.tool.ui.*
import com.pocketmedia.tool.ui.components.*

@Composable
fun ImageScreen(d: Draft) {
    val c = d.image
    val slicing = c.mode == ImageMode.SLICE_LONG
    if (d.operation == Operation.PHOTO_COMPRESS)
        Panel {
            Choices(listOf(true, false), c.enableTargetSize, { if (it) "指定大小" else "调整画质" }) {
                d.image =
                    c.copy(
                        enableTargetSize = it,
                        outputFormat =
                            if (!it && !c.outputFormat.supportsLossyQuality) OutputImageFormat.JPEG
                            else c.outputFormat,
                    )
            }
            if (c.enableTargetSize) {
                Target(
                    c.targetSizeBytes,
                    source = d.files.map { it.sizeBytes }.filter { it > 0 }.minOrNull() ?: 0,
                ) {
                    d.image = c.copy(targetSizeBytes = it)
                }
                Small("按每张照片计算，必要时缩小尺寸。", Modifier.padding(vertical = 9.dp))
            } else Scale("画质", c.quality, 35..100) { d.image = c.copy(quality = it) }
        }
    if (d.operation == Operation.PHOTO_RESIZE)
        Panel {
            NumberLine("最长边", c.maxLongEdge, 1..32000, "px") { d.image = c.copy(maxLongEdge = it) }
            Choices(listOf(800, 1280, 1920, 2560), c.maxLongEdge, { it.toString() }) {
                d.image = c.copy(maxLongEdge = it)
            }
            val size = d.info
            if (size != null && size.width > 0 && size.height > 0) {
                val factor = minOf(1.0, c.maxLongEdge.toDouble() / maxOf(size.width, size.height))
                val w = (size.width * factor).toInt().coerceAtLeast(1)
                val h = (size.height * factor).toInt().coerceAtLeast(1)
                Small(
                    (if (d.files.size > 1) "首张" else "预计") +
                        "  $w × $h px" +
                        if (factor == 1.0) "  ·  保持原尺寸" else "",
                    Modifier.padding(vertical = 9.dp),
                )
            } else Small("等比缩小，较小的照片保持原尺寸。")
        }
    if (slicing)
        Panel {
            Pick("切片方式", ImageSliceMode.entries, c.sliceMode, { it.label }) {
                d.image = c.copy(sliceMode = it)
            }
            when (c.sliceMode) {
                ImageSliceMode.BY_ASPECT -> {
                    NumberLine("宽度比例", c.sliceAspectWidth, 1..100) {
                        d.image = c.copy(sliceAspectWidth = it)
                    }
                    NumberLine("高度比例", c.sliceAspectHeight, 1..100) {
                        d.image = c.copy(sliceAspectHeight = it)
                    }
                }
                ImageSliceMode.BY_HEIGHT ->
                    NumberLine("每张高度", c.sliceHeightPx, 64..32000, "px") {
                        d.image = c.copy(sliceHeightPx = it)
                    }
                ImageSliceMode.BY_COUNT ->
                    NumberLine("均分张数", c.sliceCount, 2..50, "张") {
                        d.image = c.copy(sliceCount = it)
                    }
            }
        }
    Panel {
        PictureOptions(d)
    }
    PictureAdvanced(d)
}

@Composable
fun PictureOptions(d: Draft) {
    val raw = d.tool == MediaTab.RAW
    val c = d.image
    val r = d.raw
    val format = if (raw) r.outputFormat else c.outputFormat
    val limit = if (raw) r.enableTargetSize else c.enableTargetSize
    if (d.operation == Operation.PHOTO_FORMAT) {
        FormatList(
            OutputImageFormat.entries,
            format,
            { fmt ->
                when (fmt) {
                    OutputImageFormat.JPEG -> "JPEG" to "通用照片"
                    OutputImageFormat.WEBP -> "WebP" to "体积小，支持透明"
                    OutputImageFormat.PNG -> "PNG" to "无损，支持透明"
                    OutputImageFormat.AVIF -> "AVIF" to "高压缩率"
                }
            },
        ) {
            d.image = c.copy(outputFormat = it)
        }
    } else {
        Line("输出格式")
        Choices(
            OutputImageFormat.entries.filter {
                d.operation != Operation.PHOTO_COMPRESS || limit || it.supportsLossyQuality
            },
            format,
            { it.label.substringBefore(' ') },
        ) {
            if (raw) d.raw = r.copy(outputFormat = it) else d.image = c.copy(outputFormat = it)
        }
    }
    if (format == OutputImageFormat.AVIF) Small("设备编码器不支持时会改存 WebP。")
    if (raw || c.mode == ImageMode.SLICE_LONG || d.operation == Operation.PHOTO_RESIZE) {
        Toggle("限制文件大小", limit, if (limit) "按每个输出文件计算，必要时缩小尺寸" else null) {
            if (raw) d.raw = r.copy(enableTargetSize = it)
            else d.image = c.copy(enableTargetSize = it)
        }
        if (limit)
            Target(if (raw) r.targetSizeBytes else c.targetSizeBytes) {
                if (raw) d.raw = r.copy(targetSizeBytes = it)
                else d.image = c.copy(targetSizeBytes = it)
            }
    }
    if (format.supportsLossyQuality && (d.operation != Operation.PHOTO_COMPRESS || limit))
        Scale(if (limit) "画质上限" else "画质", if (raw) r.quality else c.quality, 35..100) {
            if (raw) d.raw = r.copy(quality = it) else d.image = c.copy(quality = it)
        }
}

@Composable
fun PictureAdvanced(d: Draft) {
    val raw = d.tool == MediaTab.RAW
    val c = d.image
    val r = d.raw
    val format = if (raw) r.outputFormat else c.outputFormat
    val exif = if (raw) r.keepExif else c.keepExif
    val resize = raw || (d.operation != Operation.PHOTO_RESIZE && c.mode != ImageMode.SLICE_LONG)
    val metadata = format == OutputImageFormat.JPEG || format == OutputImageFormat.WEBP
    if (!resize && !metadata) return
    Advanced(
        when {
            resize && metadata -> "尺寸与拍摄信息"
            resize -> "照片尺寸"
            else -> "拍摄信息"
        }
    ) {
        if (raw && r.decodeMode == RawDecodeMode.AUTO_DEVELOP) {
            Toggle("半尺寸转换", r.halfSize, "宽高减半，降低内存占用") { d.raw = r.copy(halfSize = it) }
        }
        if (resize) {
            val n = if (raw) r.maxLongEdge else c.maxLongEdge
            NumberLine("最长边 · 0 为原尺寸", n, 0..32000, "px") {
                if (raw) d.raw = r.copy(maxLongEdge = it) else d.image = c.copy(maxLongEdge = it)
            }
        }
        if (metadata) {
            Toggle("保留拍摄信息", exif, "尝试复制相机、日期等 EXIF 信息") {
                if (raw) d.raw = r.copy(keepExif = it, keepGps = false)
                else d.image = c.copy(keepExif = it, keepGps = false)
            }
            if (exif)
                Toggle("保留拍摄位置", if (raw) r.keepGps else c.keepGps, "分享照片时可能暴露地点") {
                    if (raw) d.raw = r.copy(keepGps = it) else d.image = c.copy(keepGps = it)
                }
        }
    }
}
