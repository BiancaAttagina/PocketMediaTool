package com.pocketmedia.tool.model

import android.net.Uri
import java.util.Locale
import java.util.UUID

enum class MediaTab(val label: String) {
    IMAGE("图片"),
    RAW("RAW"),
    VIDEO("视频"),
    AUDIO("音频"),
    TASKS("任务")
}

enum class OutputImageFormat(
    val label: String,
    val extension: String,
    val mimeType: String,
    val supportsLossyQuality: Boolean
) {
    JPEG("JPEG", "jpg", "image/jpeg", true),
    WEBP("WebP", "webp", "image/webp", true),
    PNG("PNG (无损)", "png", "image/png", false),
    AVIF("AVIF", "avif", "image/avif", true)
}

enum class ImageMode(val label: String) {
    CONVERT_COMPRESS("转换 / 压缩"),
    SLICE_LONG("长图切片")
}

enum class ImageSliceMode(val label: String) {
    BY_ASPECT("按比例切"),
    BY_COUNT("均分 N 张"),
    BY_HEIGHT("按高度像素")
}

enum class RawDecodeMode(val label: String, val description: String) {
    AUTO_DEVELOP("完整显影 (推荐)", "LibRaw 0.22.3 去马赛克 + 自动色调优化"),
    EMBEDDED_FIRST("极速预览优先", "优先提取内嵌 JPEG，失败或太小则自动完整解码")
}

enum class VideoOutputFormat(
    val label: String,
    val extension: String,
    val mimeType: String,
    val isAudioOnly: Boolean = false
) {
    MP4_H264("MP4 (H.264 兼容性最佳)", "mp4", "video/mp4"),
    MP4_HEVC("MP4 (H.265 体积更小)", "mp4", "video/mp4"),
    MKV_H264("MKV (H.264)", "mkv", "video/x-matroska"),
    MOV_H264("MOV (H.264)", "mov", "video/quicktime"),
    WEBM_VP9("WebM (VP9)", "webm", "video/webm"),
    EXTRACT_MP3("仅提取音频 (MP3)", "mp3", "audio/mpeg", true),
    EXTRACT_AAC("仅提取音频 (M4A/AAC)", "m4a", "audio/mp4", true),
    EXTRACT_FLAC("仅提取音频 (FLAC 无损)", "flac", "audio/flac", true),
    EXTRACT_WAV("仅提取音频 (WAV)", "wav", "audio/wav", true)
}

enum class VideoMode(val label: String) {
    CONVERT("格式转换 / 压缩"),
    TARGET_SIZE("≤ 目标大小"),
    SPLIT("分段切分")
}

enum class VideoResolutionPreset(val label: String, val maxLongEdge: Int) {
    ORIGINAL("保持原画", 0),
    P1080("1080p", 1920),
    P720("720p", 1280),
    P480("480p", 854)
}

enum class VideoFpsPreset(val label: String, val fps: Int) {
    ORIGINAL("原帧率", 0),
    FPS30("30 fps", 30),
    FPS24("24 fps", 24)
}

enum class SplitMode(val label: String) {
    RANGE("截取时间段"),
    BY_DURATION("按每段时长"),
    BY_COUNT("均分 N 段"),
    BY_MAX_SIZE("按每段大小")
}

enum class AudioOutputFormat(
    val label: String,
    val extension: String,
    val mimeType: String,
    val isLossless: Boolean
) {
    AAC("AAC (M4A)", "m4a", "audio/mp4", false),
    MP3("MP3", "mp3", "audio/mpeg", false),
    OPUS("Opus (OGG)", "ogg", "audio/ogg", false),
    FLAC("FLAC (无损)", "flac", "audio/flac", true),
    WAV("WAV (PCM)", "wav", "audio/wav", true)
}

enum class AudioMode(val label: String) {
    CONVERT("格式转换"),
    TARGET_SIZE("≤ 目标大小"),
    SPLIT("分段切分")
}

data class SelectedFile(
    val uri: Uri,
    val displayName: String,
    val sizeBytes: Long,
    val mimeType: String?
)

data class MediaInfo(
    val durationMs: Long = 0L,
    val sizeBytes: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val fps: Double = 0.0,
    val videoCodec: String = "",
    val audioCodec: String = "",
    val sampleRate: Int = 0,
    val channels: Int = 0,
    val bitRateBps: Long = 0L,
    val rotation: Int = 0
)

data class RawInfo(
    val ok: Boolean = false,
    val make: String = "",
    val model: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val thumbWidth: Int = 0,
    val thumbHeight: Int = 0,
    val thumbIsJpeg: Boolean = false,
    val error: String = ""
)

data class ImageTaskConfig(
    val mode: ImageMode = ImageMode.CONVERT_COMPRESS,
    val outputFormat: OutputImageFormat = OutputImageFormat.JPEG,
    val quality: Int = 88,
    val enableTargetSize: Boolean = false,
    val targetSizeBytes: Long = 2L * 1024L * 1024L,
    val maxLongEdge: Int = 0,
    val keepExif: Boolean = true,
    val keepGps: Boolean = false,
    val sliceMode: ImageSliceMode = ImageSliceMode.BY_ASPECT,
    val sliceAspectWidth: Int = 9,
    val sliceAspectHeight: Int = 16,
    val sliceCount: Int = 3,
    val sliceHeightPx: Int = 1920
)

data class RawTaskConfig(
    val decodeMode: RawDecodeMode = RawDecodeMode.AUTO_DEVELOP,
    val outputFormat: OutputImageFormat = OutputImageFormat.JPEG,
    val quality: Int = 92,
    val autoEnhance: Boolean = true,
    val useCameraWb: Boolean = true,
    val halfSize: Boolean = false,
    val enableTargetSize: Boolean = false,
    val targetSizeBytes: Long = 5L * 1024L * 1024L,
    val maxLongEdge: Int = 0,
    val keepExif: Boolean = true,
    val keepGps: Boolean = false
)

data class VideoTaskConfig(
    val mode: VideoMode = VideoMode.TARGET_SIZE,
    val outputFormat: VideoOutputFormat = VideoOutputFormat.MP4_H264,
    val crf: Int = 23,
    val resolution: VideoResolutionPreset = VideoResolutionPreset.ORIGINAL,
    val fps: VideoFpsPreset = VideoFpsPreset.ORIGINAL,
    val preferHardwareEncoder: Boolean = true,
    val targetSizeBytes: Long = 25L * 1024L * 1024L,
    val autoDownscaleForTarget: Boolean = true,
    val splitMode: SplitMode = SplitMode.BY_DURATION,
    val startMs: Long = 0L,
    val endMs: Long = 30_000L,
    val segmentDurationSec: Int = 30,
    val segmentCount: Int = 3,
    val segmentMaxSizeBytes: Long = 20L * 1024L * 1024L,
    val losslessSplit: Boolean = true,
    val audioBitrateKbps: Int = 128
)

data class AudioTaskConfig(
    val mode: AudioMode = AudioMode.CONVERT,
    val outputFormat: AudioOutputFormat = AudioOutputFormat.AAC,
    val bitrateKbps: Int = 192,
    val sampleRate: Int = 0, // 0 = 原样
    val channels: Int = 0,   // 0 = 原样, 1 = 单声道, 2 = 立体声
    val targetSizeBytes: Long = 5L * 1024L * 1024L,
    val splitMode: SplitMode = SplitMode.BY_DURATION,
    val startMs: Long = 0L,
    val endMs: Long = 60_000L,
    val segmentDurationSec: Int = 60,
    val segmentCount: Int = 3,
    val segmentMaxSizeBytes: Long = 5L * 1024L * 1024L,
    val losslessSplit: Boolean = true
)

sealed interface MediaTaskRequest {
    val id: String
    val title: String
    val files: List<SelectedFile>

    data class ImageBatch(
        override val id: String = UUID.randomUUID().toString(),
        override val title: String,
        override val files: List<SelectedFile>,
        val config: ImageTaskConfig
    ) : MediaTaskRequest

    data class RawBatch(
        override val id: String = UUID.randomUUID().toString(),
        override val title: String,
        override val files: List<SelectedFile>,
        val config: RawTaskConfig
    ) : MediaTaskRequest

    data class VideoJob(
        override val id: String = UUID.randomUUID().toString(),
        override val title: String,
        override val files: List<SelectedFile>,
        val config: VideoTaskConfig
    ) : MediaTaskRequest

    data class AudioBatch(
        override val id: String = UUID.randomUUID().toString(),
        override val title: String,
        override val files: List<SelectedFile>,
        val config: AudioTaskConfig
    ) : MediaTaskRequest
}

enum class TaskStatus {
    RUNNING,
    SUCCESS,
    PARTIAL,
    FAILED,
    CANCELLED
}

enum class OutputKind {
    IMAGE, VIDEO, AUDIO
}

data class OutputFileRecord(
    val name: String,
    val uri: Uri,
    val mimeType: String,
    val sizeBytes: Long,
    val kind: OutputKind,
    val note: String = ""
)

data class TaskRecord(
    val id: String,
    val title: String,
    val status: TaskStatus,
    val progress: Float = 0f,
    val stageMessage: String = "准备中…",
    val inputSizeBytes: Long = 0L,
    val outputSizeBytes: Long = 0L,
    val outputs: List<OutputFileRecord> = emptyList(),
    val warnings: List<String> = emptyList(),
    val errorMessage: String? = null,
    val createdAtMs: Long = System.currentTimeMillis()
)

object Formatters {
    fun formatSize(bytes: Long): String {
        if (bytes < 0) return "—"
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format(Locale.US, "%.2f MB", mb)
        return String.format(Locale.US, "%.2f GB", mb / 1024.0)
    }

    fun formatDuration(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%02d:%02d", m, s)
        }
    }

    fun parseTimeToMs(text: String): Long? {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return null
        val parts = cleaned.split(":")
        return try {
            when (parts.size) {
                1 -> (parts[0].toDouble() * 1000.0).toLong().coerceAtLeast(0L)
                2 -> {
                    val m = parts[0].toLong()
                    val s = parts[1].toDouble()
                    ((m * 60 + s) * 1000.0).toLong().coerceAtLeast(0L)
                }
                3 -> {
                    val h = parts[0].toLong()
                    val m = parts[1].toLong()
                    val s = parts[2].toDouble()
                    ((h * 3600 + m * 60 + s) * 1000.0).toLong().coerceAtLeast(0L)
                }
                else -> null
            }
        } catch (_: NumberFormatException) {
            null
        }
    }

    fun formatRatioChange(inputBytes: Long, outputBytes: Long): String {
        if (inputBytes <= 0 || outputBytes <= 0) return ""
        val pct = (outputBytes - inputBytes) * 100.0 / inputBytes
        return if (pct <= 0) {
            String.format(Locale.US, "%.1f%%", pct)
        } else {
            String.format(Locale.US, "+%.1f%%", pct)
        }
    }

    fun baseName(fileName: String): String {
        val dot = fileName.lastIndexOf('.')
        return if (dot > 0) fileName.substring(0, dot) else fileName
    }

    fun extension(fileName: String): String {
        val dot = fileName.lastIndexOf('.')
        return if (dot > 0 && dot < fileName.length - 1) {
            fileName.substring(dot + 1).lowercase(Locale.US)
        } else {
            ""
        }
    }
}
