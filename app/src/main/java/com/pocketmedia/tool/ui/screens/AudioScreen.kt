package com.pocketmedia.tool.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import com.pocketmedia.tool.engine.*
import kotlin.math.roundToLong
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
    if (target) AudioLimitControl(d)
    Panel {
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
            val auto = if (target) "自动" else "与原文件相同"
            Pick("声道", listOf(0, 1, 2), c.channels, { listOf(auto, "单声道", "立体声")[it] }) {
                d.audio = c.copy(channels = it)
            }
        }
}

@Composable
private fun AudioLimitControl(d: Draft) {
    val files = d.files
    val context = LocalContext.current.applicationContext
    LaunchedEffect(d, files) {
        // Probe only the compression editor. Keep the results while adjusting the slider.
        val metadata = files.mapIndexed { index, file ->
            file to (d.audioMetadata[file] ?: d.info?.takeIf { index == 0 }
                ?: MediaProbe.probeUriFast(context, file))
        }.toMap()
        if (files == d.files) d.audioMetadata = metadata
    }
    val check = d.audioPreflight() ?: return
    val source = files.map { it.sizeBytes }.filter { it > 0 }.minOrNull() ?: 0L
    val bytes = d.audio.targetSizeBytes
    val upper = when {
        source <= 0 -> 100 * AUDIO_MB
        else -> roundAudioLimitUp(source).coerceAtLeast(128000L)
    }
    val presets = when {
        upper >= 100 * AUDIO_MB -> listOf(20L, 50L, 70L, 100L).map { it * AUDIO_MB }
        upper >= 50 * AUDIO_MB -> listOf(5L, 10L, 20L, 50L).map { it * AUDIO_MB }
        upper >= 20 * AUDIO_MB -> listOf(2L, 5L, 10L, 20L).map { it * AUDIO_MB }
        upper >= 5 * AUDIO_MB -> listOf(500000L, AUDIO_MB, 2 * AUDIO_MB, 5 * AUDIO_MB)
        else -> listOf(1L, 2L, 3L).map { (upper * it / 4000 * 1000).coerceAtLeast(AUDIO_MIN) }
    }
    fun change(next: Long) {
        d.audio = d.audio.copy(targetSizeBytes = next.coerceIn(AUDIO_MIN, AUDIO_MAX))
    }
    val label = if (files.size > 1) "每个文件上限" else "文件大小上限"
    Panel {
        SizeEntry(bytes, 32, label, 1000L, ::change) { value, edit ->
            Row(
                Modifier.fillMaxWidth()
                    .clickable(role = Role.Button, onClickLabel = "输入精确大小", onClick = edit)
                    .heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label, Modifier.weight(1f), fontWeight = FontWeight.Medium, fontSize = 15.sp)
                Text(value, Modifier.widthIn(max = 160.dp), fontSize = 24.sp, lineHeight = 30.sp,
                    fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(8.dp))
                Icon(Icons.Rounded.Edit, null, Modifier.size(17.dp), tint = colors.onSurfaceVariant)
            }
        }
        val step = when {
            upper >= 50 * AUDIO_MB -> AUDIO_MB
            upper >= 5 * AUDIO_MB -> AUDIO_MB / 10
            upper >= AUDIO_MB -> 10000L
            else -> 1000L
        }
        val ink = colors.onSurface
        Slider(
            value = bytes.coerceAtMost(upper).toFloat(),
            valueRange = AUDIO_MIN.toFloat()..upper.toFloat(),
            onValueChange = { v ->
                val snapped = (v.toDouble() / step).roundToLong() * step
                change(if (v >= upper.toFloat()) upper else snapped.coerceIn(AUDIO_MIN, upper))
            },
            modifier = Modifier.fillMaxWidth().semantics {
                contentDescription = "调整大小上限"
                stateDescription = audioSize(bytes)
            },
            colors = SliderDefaults.colors(
                thumbColor = ink,
                activeTrackColor = ink,
                inactiveTrackColor = colors.surfaceVariant,
            ),
        )
        Choices(presets, bytes, ::audioSize, ::change)
        Spacer(Modifier.height(8.dp))
        HorizontalDivider(color = colors.outlineVariant)
        Column(
            Modifier.fillMaxWidth().padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            when {
                check.pending -> Small("正在读取录音时长…")
                check.blocked -> {
                    val count = check.plans.count { !it.feasible }
                    Text(
                        if (files.size > 1) "有 $count 个文件超出当前上限" else "当前设置无法压到这个大小",
                        color = colors.error, fontWeight = FontWeight.SemiBold,
                    )
                    val suggested = check.suggested
                    if (suggested != null && check.plans.all { it.minimumBytes <= AUDIO_MAX }) {
                        val alternative = if (d.audio.outputFormat == AudioOutputFormat.MP3)
                            "也可换成 M4A 或 Opus。" else ""
                        Small("按当前格式和时长，建议将上限调至 ${audioSize(suggested)} 或更高。$alternative")
                        OutlinedButton({ change(suggested) }) {
                            Text("改为 ${audioSize(suggested)}")
                        }
                    } else Small("请改用更低的采样率、单声道，或先分段。")
                }
                check.unknown > 0 -> Small("有 ${check.unknown} 个文件无法预读时长。处理时会重新检查，超限不保存。")
                check.plans.isNotEmpty() -> {
                    val low = check.plans.minOf { it.estimatedBytes }
                    val high = check.plans.maxOf { it.estimatedBytes }
                    val estimate = if (low == high) audioSize(high) else "${audioSize(low)} 至 ${audioSize(high)}"
                    Text(
                        if (files.size > 1) "每个文件预计 $estimate" else "预计导出 $estimate",
                        fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                    )
                    val plan = check.plans.singleOrNull()
                    if (plan != null) Small(plan.details())
                    if (source > 0 && bytes >= source) Small("上限不低于原文件，导出后可能更大。")
                    if (d.audio.channels == 0 && check.plans.any { it.channels == 1 } &&
                        (d.info?.channels ?: 0) > 1 && files.size == 1)
                        Small("将转为单声道，适合语音。保留立体声请提高上限。")
                    else if (check.plans.any { it.bps / it.channels < 20000 })
                        Small("码率较低，适合语音。保留音乐细节请提高上限。")
                }
            }
        }
    }
}
