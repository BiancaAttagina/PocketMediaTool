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
fun VideoScreen(d: Draft) {
    val c = d.video
    val split = c.mode == VideoMode.SPLIT
    val target = c.mode == VideoMode.TARGET_SIZE
    val extract = c.mode == VideoMode.CONVERT && c.outputFormat.isAudioOnly
    val formats =
        VideoOutputFormat.entries.filter {
            if (extract) it.isAudioOnly
            else !it.isAudioOnly && (!(target || split) || it != VideoOutputFormat.WEBM_VP9)
        }
    Panel {
        Choices(
            listOf("转格式", "压缩", "分段", "提取音频"),
            when {
                extract -> "提取音频"
                target -> "压缩"
                split -> "分段"
                else -> "转格式"
            },
        ) { mode ->
            val out =
                when {
                    mode == "提取音频" -> VideoOutputFormat.EXTRACT_MP3
                    c.outputFormat.isAudioOnly ||
                        (mode != "转格式" && c.outputFormat == VideoOutputFormat.WEBM_VP9) ->
                        VideoOutputFormat.MP4_H264
                    else -> c.outputFormat
                }
            d.video =
                c.copy(
                    mode =
                        when (mode) {
                            "压缩" -> VideoMode.TARGET_SIZE
                            "分段" -> VideoMode.SPLIT
                            else -> VideoMode.CONVERT
                        },
                    outputFormat = out,
                )
        }
        if (split) SplitOptions(d)
        if (!split || !c.losslessSplit) {
            Pick(
                "输出格式",
                formats,
                c.outputFormat,
                { it.label.replace("仅提取音频 ", "").replace(" 兼容性最佳", "").replace(" 体积更小", "") },
            ) {
                d.video = c.copy(outputFormat = it)
            }
            if (target) {
                Target(c.targetSizeBytes, 256) { d.video = c.copy(targetSizeBytes = it) }
                Small("大小为估算值，过小时会提示实际输出大小。")
            }
            if (!extract && !split)
                Pick("分辨率上限", VideoResolutionPreset.entries, c.resolution, { it.label }) {
                    d.video = c.copy(resolution = it)
                }
            if (!target && !extract && (split || !hardware(c))) {
                Scale("压缩强度 · 越低越清晰", c.crf, 16..36) { d.video = c.copy(crf = it) }
            }
        }
    }
    if (
        !split &&
            (!extract ||
                c.outputFormat in
                    listOf(VideoOutputFormat.EXTRACT_AAC, VideoOutputFormat.EXTRACT_MP3))
    ) {
        Advanced {
            if (!extract) {
                Pick("帧率上限", VideoFpsPreset.entries, c.fps, { it.label }) {
                    d.video = c.copy(fps = it)
                }
                if (target && c.resolution == VideoResolutionPreset.ORIGINAL)
                    Toggle("按大小自动调整分辨率", c.autoDownscaleForTarget) {
                        d.video = c.copy(autoDownscaleForTarget = it)
                    }
                if (c.outputFormat.extension == "mp4" && c.fps == VideoFpsPreset.ORIGINAL)
                    Toggle("优先硬件加速", c.preferHardwareEncoder, "由设备决定编码质量，不支持时转为软件编码") {
                        d.video = c.copy(preferHardwareEncoder = it)
                    }
            }
            if (!hardware(c) && c.outputFormat != VideoOutputFormat.WEBM_VP9)
                Pick(
                    "音频码率",
                    listOf(64, 96, 128, 160, 192, 256, 320),
                    c.audioBitrateKbps,
                    { "$it kbps" },
                ) {
                    d.video = c.copy(audioBitrateKbps = it)
                }
        }
    }
}

private fun hardware(c: VideoTaskConfig) =
    c.preferHardwareEncoder && c.outputFormat.extension == "mp4" && c.fps == VideoFpsPreset.ORIGINAL

@Composable
fun SplitOptions(d: Draft) {
    val video = d.tool == MediaTab.VIDEO
    val a = d.audio
    val v = d.video
    val mode = if (video) v.splitMode else a.splitMode
    Pick("分段方式", SplitMode.entries, mode, { it.label }) {
        if (video) d.video = v.copy(splitMode = it) else d.audio = a.copy(splitMode = it)
    }
    when (mode) {
        SplitMode.RANGE -> {
            val start = if (video) v.startMs else a.startMs
            val end = if (video) v.endMs else a.endMs
            val max = d.info?.durationMs?.takeIf { it > 0 } ?: Long.MAX_VALUE
            fun label(t: Long) =
                java.math.BigDecimal.valueOf(t, 3).stripTrailingZeros().toPlainString()
            Entry(
                "开始时间",
                label(start),
                "秒",
                "秒数或 分:秒，须早于结束时间",
                true,
                { Formatters.parseTimeToMs(it)?.let { x -> x <= end - 100 } == true },
            ) {
                val ms = Formatters.parseTimeToMs(it)!!
                if (video) d.video = v.copy(startMs = ms) else d.audio = a.copy(startMs = ms)
            }
            Entry(
                "结束时间",
                label(end),
                "秒",
                "须在文件时长内，片段至少 0.1 秒",
                true,
                { Formatters.parseTimeToMs(it)?.let { x -> x in (start + 100)..max } == true },
            ) {
                val ms = Formatters.parseTimeToMs(it)!!
                if (video) d.video = v.copy(endMs = ms) else d.audio = a.copy(endMs = ms)
            }
        }
        SplitMode.BY_COUNT ->
            NumberLine("均分段数", if (video) v.segmentCount else a.segmentCount, 2..50, "段") {
                if (video) d.video = v.copy(segmentCount = it)
                else d.audio = a.copy(segmentCount = it)
            }
        SplitMode.BY_DURATION ->
            NumberLine(
                "每段时长",
                if (video) v.segmentDurationSec else a.segmentDurationSec,
                1..86400,
                "秒",
            ) {
                if (video) d.video = v.copy(segmentDurationSec = it)
                else d.audio = a.copy(segmentDurationSec = it)
            }
        SplitMode.BY_MAX_SIZE ->
            Target(
                if (video) v.segmentMaxSizeBytes else a.segmentMaxSizeBytes,
                if (video) 256 else 32,
                "每段大小（估算）",
            ) {
                if (video) d.video = v.copy(segmentMaxSizeBytes = it)
                else d.audio = a.copy(segmentMaxSizeBytes = it)
            }
    }
    Toggle("快速无损切分", if (video) v.losslessSplit else a.losslessSplit, "保留原格式，切点可能有偏差。关闭后重新编码。") {
        if (video) d.video = v.copy(losslessSplit = it) else d.audio = a.copy(losslessSplit = it)
    }
}
