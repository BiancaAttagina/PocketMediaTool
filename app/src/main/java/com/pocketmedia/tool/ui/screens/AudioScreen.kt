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
fun AudioScreen(d: Draft) {
    val c = d.audio
    val target = c.mode == AudioMode.TARGET_SIZE
    val split = c.mode == AudioMode.SPLIT
    val copy = split && c.losslessSplit
    Panel {
        if (target) {
            Target(
                c.targetSizeBytes,
                source = d.files.map { it.sizeBytes }.filter { it > 0 }.minOrNull() ?: 0,
            ) {
                d.audio = c.copy(targetSizeBytes = it)
            }
            Small("每个文件单独计算，实际大小取决于时长与码率。", Modifier.padding(vertical = 6.dp))
        }
        if (split) SplitOptions(d)
        if (!copy) {
            if (!target && !split)
                FormatList(
                    AudioOutputFormat.entries,
                    c.outputFormat,
                    { fmt ->
                        when (fmt) {
                            AudioOutputFormat.MP3 -> "MP3" to "通用音频"
                            AudioOutputFormat.AAC -> "M4A" to "AAC 编码"
                            AudioOutputFormat.OPUS -> "Opus" to "OGG · 适合语音"
                            AudioOutputFormat.FLAC -> "FLAC" to "无损压缩"
                            AudioOutputFormat.WAV -> "WAV" to "未压缩 PCM"
                        }
                    },
                ) {
                    d.audio = c.copy(outputFormat = it, sampleRate = 0)
                }
            else
                Pick(
                    "输出格式",
                    AudioOutputFormat.entries.filterNot { target && it.isLossless },
                    c.outputFormat,
                    { it.label },
                ) {
                    d.audio = c.copy(outputFormat = it, sampleRate = 0)
                }
            if (!target && !c.outputFormat.isLossless) {
                Pick(
                    "码率",
                    listOf(48, 64, 96, 128, 160, 192, 256, 320),
                    c.bitrateKbps,
                    { "$it kbps" },
                ) {
                    d.audio = c.copy(bitrateKbps = it)
                }
            }
        }
    }
    if (!copy)
        Advanced("采样率与声道") {
            val rates =
                if (c.outputFormat == AudioOutputFormat.OPUS)
                    listOf(0, 8000, 12000, 16000, 24000, 48000)
                else listOf(0, 8000, 16000, 22050, 32000, 44100, 48000)
            Pick("采样率", rates, c.sampleRate, { if (it == 0) "自动" else "$it Hz" }) {
                d.audio = c.copy(sampleRate = it)
            }
            Pick("声道", listOf(0, 1, 2), c.channels, { listOf("与原文件相同", "单声道", "立体声")[it] }) {
                d.audio = c.copy(channels = it)
            }
        }
}
