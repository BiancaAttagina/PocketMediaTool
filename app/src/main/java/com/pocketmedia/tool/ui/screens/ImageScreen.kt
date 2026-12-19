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
    Panel {
        Choices(
            ImageMode.entries,
            c.mode,
            { if (it == ImageMode.SLICE_LONG) "切分长图" else "转换与压缩" },
        ) {
            d.image = c.copy(mode = it)
        }
        if (slicing) {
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
    Line("输出格式")
    Choices(OutputImageFormat.entries, format, { it.label.substringBefore(' ') }) {
        if (raw) d.raw = r.copy(outputFormat = it) else d.image = c.copy(outputFormat = it)
    }
    if (format == OutputImageFormat.AVIF) Small("设备编码器不支持时会改存 WebP。")
    Toggle("限制文件大小", limit, if (limit) "按每个输出文件计算，必要时缩小尺寸" else null) {
        if (raw) d.raw = r.copy(enableTargetSize = it) else d.image = c.copy(enableTargetSize = it)
    }
    if (limit)
        Target(if (raw) r.targetSizeBytes else c.targetSizeBytes) {
            if (raw) d.raw = r.copy(targetSizeBytes = it)
            else d.image = c.copy(targetSizeBytes = it)
        }
    if (format.supportsLossyQuality)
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
    Advanced {
        if (raw && r.decodeMode == RawDecodeMode.AUTO_DEVELOP) {
            Toggle("自动亮度", r.autoEnhance) { d.raw = r.copy(autoEnhance = it) }
            Toggle("使用相机白平衡", r.useCameraWb) { d.raw = r.copy(useCameraWb = it) }
            Toggle("半尺寸转换", r.halfSize, "宽高减半，降低内存占用") { d.raw = r.copy(halfSize = it) }
        }
        if (raw || c.mode != ImageMode.SLICE_LONG) {
            val n = if (raw) r.maxLongEdge else c.maxLongEdge
            NumberLine("最长边 · 0 为原尺寸", n, 0..32000, "px") {
                if (raw) d.raw = r.copy(maxLongEdge = it) else d.image = c.copy(maxLongEdge = it)
            }
        }
        if (format == OutputImageFormat.JPEG || format == OutputImageFormat.WEBP) {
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
