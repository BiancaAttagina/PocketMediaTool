package com.pocketmedia.tool.engine

import com.pocketmedia.tool.model.AudioOutputFormat
import com.pocketmedia.tool.model.AudioTaskConfig
import com.pocketmedia.tool.model.MediaInfo
import java.math.BigDecimal
import kotlin.math.ceil
import kotlin.math.floor

/** Audio upload limits use decimal units. Never round a user limit up to the next MiB. */
internal const val AUDIO_MB = 1_000_000L
internal const val AUDIO_MIN = 32_000L
internal const val AUDIO_MAX = 4096L * AUDIO_MB

internal fun audioSize(bytes: Long): String =
    when {
        bytes < 0 -> "未知"
        bytes < 1000 -> "$bytes B"
        bytes < AUDIO_MB -> "${decimal(bytes / 1000.0)} KB"
        else -> "${decimal(bytes / AUDIO_MB.toDouble())} MB"
    }

internal fun decimal(value: Double): String =
    BigDecimal.valueOf(value).setScale(2, java.math.RoundingMode.HALF_UP)
        .stripTrailingZeros().toPlainString()

internal fun roundAudioLimitUp(bytes: Long): Long {
    val unit = if (bytes < AUDIO_MB) 1000L else AUDIO_MB
    return ((bytes + unit - 1) / unit * unit).coerceIn(AUDIO_MIN, AUDIO_MAX)
}

private val aacRates = listOf(8000, 11025, 12000, 16000, 22050, 24000, 32000, 44100, 48000)
private val opusRates = listOf(8000, 12000, 16000, 24000, 48000)
private val mp3Low = listOf(16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160)
private val mp3High = listOf(32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320)
private const val HEADROOM = 0.97

/** Describes a full-length encode. Only the final byte count is authoritative. */
internal data class AudioPlan(
    val format: AudioOutputFormat,
    val rate: Int,
    val channels: Int,
    val seconds: Double,
    val overheadBytes: Long,
    val minimumBps: Int,
    val limit: Long,
) {
    private val availableBps = floor((limit - overheadBytes) * 8.0 * HEADROOM / seconds).toInt()
    val minimumBytes: Long = overheadBytes + ceil(minimumBps * seconds / (8 * HEADROOM)).toLong()
    val feasible: Boolean get() = availableBps >= minimumBps
    val bps: Int = quantize(availableBps.coerceAtLeast(minimumBps))
    val estimatedBytes: Long = overheadBytes + ceil(bps * seconds / 8).toLong()

    private fun quantize(maxBps: Int): Int =
        when (format) {
            AudioOutputFormat.MP3 -> {
                val options = if (rate < 32000) mp3Low else mp3High
                options.last { it * 1000 <= maxBps } * 1000
            }
            // One 20 ms Opus packet can only contain a whole number of bytes.
            AudioOutputFormat.OPUS -> (maxBps.coerceAtMost(256000) / 400) * 400
            else -> (minOf(maxBps, 320000, rate * channels * 6) / 100) * 100
        }

    fun lowerBitrate(current: Int, actual: Long): Int? {
        if (actual <= limit || current <= minimumBps) return null
        val corrected = (current * (limit.toDouble() / actual) * .95).toInt()
        return quantize(corrected.coerceIn(minimumBps, current - 1)).takeIf { it < current }
    }

    fun details(bits: Int = bps): String =
        "${decimal(bits / 1000.0)} kbps · ${decimal(rate / 1000.0)} kHz · " +
            if (channels == 1) "单声道" else "立体声"
}

/** Shared by the preflight and the worker, which probes the actual local input again. */
internal fun planAudio(config: AudioTaskConfig, info: MediaInfo): AudioPlan {
    require(info.durationMs > 0) { "无法读取时长，请尝试直接转换" }
    val format = config.outputFormat
    require(!format.isLossless) { "无损格式无法指定文件上限，请选择 M4A、MP3 或 Opus" }
    require(config.targetSizeBytes in AUDIO_MIN..AUDIO_MAX) { "请检查文件大小上限" }
    val seconds = info.durationMs / 1000.0
    val grossBps = config.targetSizeBytes * 8.0 / seconds
    val channels = when (config.channels) {
        1, 2 -> config.channels
        else -> if (info.channels == 1 || grossBps < 32000) 1 else 2
    }
    val perChannel = grossBps / channels
    val autoRate = when {
        perChannel < 17000 -> 16000
        perChannel < 25000 -> 24000
        perChannel < 35000 -> 32000
        else -> 48000
    }
    val supported = if (format == AudioOutputFormat.OPUS) opusRates else aacRates
    val rate = if (config.sampleRate > 0) {
        require(config.sampleRate in supported) { "当前格式不支持这一采样率" }
        config.sampleRate
    } else {
        val ceiling = minOf(autoRate, info.sampleRate.takeIf { it > 0 } ?: 48000)
        supported.lastOrNull { it <= ceiling } ?: supported.first()
    }
    // A larger budget can cross an automatic rate/channel boundary before it covers
    // the new overhead. Keep the lower setting available until the upgrade fits.
    fun candidate(rate: Int, channels: Int): AudioPlan {
        // Practical quality floors, not codec specifications. Never force a higher rate than fits.
        val minimum = when (format) {
            AudioOutputFormat.MP3 -> if (rate >= 32000) 32000 else 16000
            AudioOutputFormat.OPUS -> 8000 * channels
            else -> channels * when {
                rate <= 16000 -> 12000
                rate <= 24000 -> 16000
                rate <= 32000 -> 20000
                else -> 24000
            }
        }
        // AAC sample-size table: one 4-byte entry per 1024 samples. Opus page headers and lacing
        // are appreciable on multi-hour recordings. MP3 uses CBR plus an ID3/Xing header.
        val overhead = when (format) {
            AudioOutputFormat.AAC -> 4096L + 4 * ceil(seconds * rate / 1024).toLong()
            AudioOutputFormat.OPUS -> 4096L + ceil(seconds * (27 + 50 * ceil(grossBps / 102000).coerceIn(1.0, 3.0))).toLong()
            else -> 4096L
        }
        return AudioPlan(format, rate, channels, seconds, overhead, minimum, config.targetSizeBytes)
    }
    var plan = candidate(rate, channels)
    if (!plan.feasible && config.sampleRate == 0) {
        for (lower in listOf(32000, 24000, 16000)) {
            if (lower >= rate || lower !in supported) continue
            plan = candidate(lower, channels)
            if (plan.feasible) return plan
        }
    }
    if (!plan.feasible && channels == 2 && config.channels == 0)
        return candidate(plan.rate, 1)
    return plan
}
