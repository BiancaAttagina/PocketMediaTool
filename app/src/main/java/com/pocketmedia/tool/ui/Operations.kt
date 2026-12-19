package com.pocketmedia.tool.ui

import com.pocketmedia.tool.model.*

val MediaTab.title: String
    get() = if (this == MediaTab.IMAGE) "照片" else label

enum class Operation(val type: MediaTab, val title: String, val hint: String) {
    PHOTO_FORMAT(MediaTab.IMAGE, "转换格式", "JPEG、PNG、WebP、AVIF"),
    PHOTO_COMPRESS(MediaTab.IMAGE, "压缩照片", "按文件大小或画质"),
    PHOTO_RESIZE(MediaTab.IMAGE, "调整尺寸", "等比缩小，指定最长边"),
    PHOTO_SLICE(MediaTab.IMAGE, "切分长图", "按比例、高度或张数"),
    RAW_DEVELOP(MediaTab.RAW, "RAW 转换", "调整曝光、白平衡和色彩风格"),
    RAW_EMBEDDED(MediaTab.RAW, "提取机内照片", "使用相机内嵌的 JPEG"),
    VIDEO_FORMAT(MediaTab.VIDEO, "转换格式", "MP4、MOV、MKV、WebM"),
    VIDEO_COMPRESS(MediaTab.VIDEO, "压缩视频", "指定目标大小和分辨率"),
    VIDEO_TRIM(MediaTab.VIDEO, "截取片段", "选择一段保留"),
    VIDEO_SPLIT(MediaTab.VIDEO, "分成多段", "按时长、段数或大小"),
    VIDEO_EXTRACT(MediaTab.VIDEO, "提取音频", "MP3、M4A、FLAC、WAV"),
    AUDIO_FORMAT(MediaTab.AUDIO, "转换格式", "MP3、M4A、Opus、FLAC、WAV"),
    AUDIO_COMPRESS(MediaTab.AUDIO, "压缩音频", "指定目标文件大小"),
    AUDIO_TRIM(MediaTab.AUDIO, "截取片段", "选择一段保留"),
    AUDIO_SPLIT(MediaTab.AUDIO, "分成多段", "按时长、段数或大小");

    val trim
        get() = this == VIDEO_TRIM || this == AUDIO_TRIM
}

fun operations(type: MediaTab) = Operation.entries.filter { it.type == type }

// Use useful starting values even for short clips. The encoded size is still an estimate.
internal fun sizeGoal(files: List<SelectedFile>, default: Long, minKb: Int = 32): Long {
    val known = files.map { it.sizeBytes }.filter { it > 0 }.minOrNull() ?: return default
    val minimum = minKb * 1024L
    if (known > default) return default
    return maxOf(minimum, (known / 2 / 1024) * 1024)
}

// Each action has its own settings. Changing actions never transfers a hidden constraint.
fun Operation.newDraft(files: List<SelectedFile>, info: MediaInfo?): Draft {
    val op = this
    val length = info?.durationMs?.takeIf { it > 0 } ?: Long.MAX_VALUE
    return Draft(op).apply {
        this.files = files
        this.info = info
        when (op) {
            Operation.PHOTO_COMPRESS ->
                image =
                    image.copy(
                        enableTargetSize = true,
                        targetSizeBytes = sizeGoal(files, image.targetSizeBytes),
                    )
            Operation.PHOTO_RESIZE -> image = image.copy(maxLongEdge = 1920)
            Operation.PHOTO_SLICE -> image = image.copy(mode = ImageMode.SLICE_LONG)
            Operation.RAW_EMBEDDED -> raw = raw.copy(decodeMode = RawDecodeMode.EMBEDDED_FIRST)
            Operation.VIDEO_COMPRESS ->
                video =
                    video.copy(
                        mode = VideoMode.TARGET_SIZE,
                        targetSizeBytes = sizeGoal(files, video.targetSizeBytes, 256),
                    )
            Operation.VIDEO_EXTRACT ->
                video = video.copy(outputFormat = VideoOutputFormat.EXTRACT_MP3)
            Operation.VIDEO_TRIM,
            Operation.VIDEO_SPLIT ->
                video =
                    video.copy(
                        mode = VideoMode.SPLIT,
                        splitMode = if (op.trim) SplitMode.RANGE else SplitMode.BY_DURATION,
                        losslessSplit = !op.trim,
                        endMs = minOf(30_000L, length),
                    )
            Operation.AUDIO_COMPRESS ->
                audio =
                    audio.copy(
                        mode = AudioMode.TARGET_SIZE,
                        targetSizeBytes = sizeGoal(files, audio.targetSizeBytes),
                    )
            Operation.AUDIO_TRIM,
            Operation.AUDIO_SPLIT ->
                audio =
                    audio.copy(
                        mode = AudioMode.SPLIT,
                        splitMode = if (op.trim) SplitMode.RANGE else SplitMode.BY_DURATION,
                        losslessSplit = !op.trim,
                        endMs = minOf(60_000L, length),
                    )
            else -> Unit
        }
    }
}

val Draft.outputName: String
    get() =
        when (tool) {
            MediaTab.IMAGE -> image.outputFormat.label.substringBefore(' ')
            MediaTab.RAW -> raw.outputFormat.label.substringBefore(' ')
            MediaTab.AUDIO ->
                if (audio.mode == AudioMode.SPLIT && audio.losslessSplit) "原格式"
                else audio.outputFormat.extension.uppercase()
            MediaTab.VIDEO ->
                if (video.mode == VideoMode.SPLIT && video.losslessSplit) "原格式"
                else video.outputFormat.extension.uppercase()
            else -> ""
        }

data class Selection(val files: List<SelectedFile>, val info: MediaInfo?)
