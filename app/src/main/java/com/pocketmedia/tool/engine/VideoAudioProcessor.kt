package com.pocketmedia.tool.engine

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegSession
import com.arthenica.ffmpegkit.ReturnCode
import com.pocketmedia.tool.model.AudioMode
import com.pocketmedia.tool.model.AudioOutputFormat
import com.pocketmedia.tool.model.AudioTaskConfig
import com.pocketmedia.tool.model.Formatters
import com.pocketmedia.tool.model.MediaInfo
import com.pocketmedia.tool.model.OutputFileRecord
import com.pocketmedia.tool.model.OutputKind
import com.pocketmedia.tool.model.SelectedFile
import com.pocketmedia.tool.model.SplitMode
import com.pocketmedia.tool.model.VideoMode
import com.pocketmedia.tool.model.VideoOutputFormat
import com.pocketmedia.tool.model.VideoResolutionPreset
import com.pocketmedia.tool.model.VideoTaskConfig
import java.io.File
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class VideoAudioProcessor(
    private val context: Context,
    private val isCancelled: () -> Boolean,
    private val onProgress: (progress: Float, message: String) -> Unit,
    private val saved: (OutputFileRecord) -> Unit,
) {
    private val activeFfmpegSession = AtomicReference<FFmpegSession?>(null)
    private val activeTransformer = AtomicReference<Transformer?>(null)
    private val mainHandler = Handler(Looper.getMainLooper())

    @OptIn(UnstableApi::class)
    fun cancelActive() {
        activeFfmpegSession.getAndSet(null)?.let { runCatching { it.cancel() } }
        activeTransformer.getAndSet(null)?.let { transformer ->
            mainHandler.post { runCatching { transformer.cancel() } }
        }
    }

    suspend fun processVideoJob(
        file: SelectedFile,
        config: VideoTaskConfig,
        workDir: File,
    ): ImageProcessor.BatchResult {
        val outputs = mutableListOf<OutputFileRecord>()
        val warnings = mutableListOf<String>()
        val cachedInput = StorageHelper.copyUriToCache(context, file, workDir, "vid_in")

        try {
            checkCancelled()
            onProgress(0.03f, "正在读取视频参数…")
            val info = MediaProbe.probeFile(cachedInput)
            val baseName = Formatters.baseName(file.displayName)

            when (config.mode) {
                VideoMode.CONVERT -> {
                    if (config.outputFormat.isAudioOnly) {
                        val outFile =
                            File(workDir, "${baseName}_audio.${config.outputFormat.extension}")
                        val args = buildExtractAudioArgs(cachedInput, outFile, config)
                        runFfmpegWithProgress(args, info.durationMs, 0.05f, 0.90f, "正在提取音频…")
                        val record =
                            saveOutput(
                                context,
                                outFile,
                                outFile.name,
                                config.outputFormat.mimeType,
                                OutputKind.AUDIO,
                                "从视频提取音轨",
                            )
                        outputs.add(record.also(saved))
                    } else {
                        val outFile =
                            File(workDir, "${baseName}_conv.${config.outputFormat.extension}")
                        val usedHw =
                            tryMedia3Convert(
                                cachedInput,
                                outFile,
                                info,
                                config,
                                targetBitrateBps = 0,
                            )
                        if (!usedHw) {
                            val args = buildVideoConvertArgs(cachedInput, outFile, info, config)
                            runFfmpegWithProgress(args, info.durationMs, 0.05f, 0.92f, "正在转码视频…")
                        }
                        val record =
                            saveOutput(
                                context,
                                outFile,
                                outFile.name,
                                config.outputFormat.mimeType,
                                OutputKind.VIDEO,
                                if (usedHw) "Media3 硬件加速" else "FFmpeg 编码",
                            )
                        outputs.add(record.also(saved))
                    }
                }

                VideoMode.TARGET_SIZE -> {
                    if (config.outputFormat.isAudioOnly) {
                        warnings.add("提取纯音频时建议切换到「音频」页签使用目标大小压缩")
                        val outFile =
                            File(workDir, "${baseName}_audio.${config.outputFormat.extension}")
                        runFfmpegWithProgress(
                            buildExtractAudioArgs(cachedInput, outFile, config),
                            info.durationMs,
                            0.05f,
                            0.90f,
                            "正在提取音频…",
                        )
                        outputs.add(
                            StorageHelper.saveToGalleryOrMusic(
                                    context,
                                    outFile,
                                    outFile.name,
                                    config.outputFormat.mimeType,
                                    OutputKind.AUDIO,
                                )
                                .also(saved)
                        )
                    } else {
                        val targetFormat =
                            if (config.outputFormat == VideoOutputFormat.WEBM_VP9) {
                                VideoOutputFormat.MP4_H264
                            } else config.outputFormat
                        if (config.outputFormat == VideoOutputFormat.WEBM_VP9) {
                            warnings.add("指定目标大小模式已切换为 MP4 (H.264) 以确保体积控制精确")
                        }
                        val outFile = File(workDir, "${baseName}_target.${targetFormat.extension}")
                        val note =
                            encodeVideoToTargetSize(
                                cachedInput,
                                outFile,
                                info,
                                config,
                                targetFormat,
                                workDir,
                                warnings,
                            )
                        val record =
                            saveOutput(
                                context,
                                outFile,
                                outFile.name,
                                targetFormat.mimeType,
                                OutputKind.VIDEO,
                                note,
                            )
                        outputs.add(record.also(saved))
                    }
                }

                VideoMode.SPLIT -> {
                    val segments =
                        computeSegments(
                            info,
                            config.splitMode,
                            config.startMs,
                            config.endMs,
                            config.segmentDurationSec,
                            config.segmentCount,
                            config.segmentMaxSizeBytes,
                            cachedInput.length(),
                        )
                    if (segments.isEmpty()) {
                        throw IllegalArgumentException("无法根据当前参数计算有效分段，请检查起止时间或时长")
                    }
                    val outExt =
                        if (config.losslessSplit) {
                            Formatters.extension(file.displayName).ifEmpty { "mp4" }
                        } else {
                            config.outputFormat.extension.takeUnless {
                                config.outputFormat.isAudioOnly
                            } ?: "mp4"
                        }
                    val outMime = guessVideoMime(outExt)

                    segments.forEachIndexed { idx, (startMs, endMs) ->
                        checkCancelled()
                        val segDurMs = (endMs - startMs).coerceAtLeast(100L)
                        val segFile =
                            File(
                                workDir,
                                "${baseName}_part${String.format(Locale.ROOT, "%02d", idx + 1)}.$outExt",
                            )
                        val startFrac = 0.05f + 0.90f * (idx.toFloat() / segments.size)
                        val spanFrac = 0.90f / segments.size
                        val label =
                            "正在切分第 ${idx + 1}/${segments.size} 段 (${Formatters.formatDuration(startMs)}-${Formatters.formatDuration(endMs)})"

                        val args =
                            buildSplitArgs(
                                input = cachedInput,
                                output = segFile,
                                startMs = startMs,
                                durationMs = segDurMs,
                                lossless = config.losslessSplit,
                                videoFormat =
                                    config.outputFormat.takeUnless { it.isAudioOnly }
                                        ?: VideoOutputFormat.MP4_H264,
                                crf = config.crf,
                            )
                        runFfmpegWithProgress(args, segDurMs, startFrac, spanFrac, label)
                        val record =
                            saveOutput(
                                context,
                                segFile,
                                segFile.name,
                                outMime,
                                OutputKind.VIDEO,
                                "${Formatters.formatDuration(startMs)}-${Formatters.formatDuration(endMs)}",
                            )
                        outputs.add(record.also(saved))
                        segFile.delete()
                        if (
                            config.splitMode == SplitMode.BY_MAX_SIZE &&
                                record.sizeBytes > config.segmentMaxSizeBytes
                        ) {
                            warnings.add(
                                "${record.name} 为 ${Formatters.formatSize(record.sizeBytes)}，略大于单段目标（无损切分受关键帧与局部码率波动影响）"
                            )
                        }
                    }
                }
            }

            val totalOut = outputs.sumOf { it.sizeBytes }
            return ImageProcessor.BatchResult(outputs, warnings, cachedInput.length(), totalOut)
        } finally {
            cachedInput.delete()
        }
    }

    suspend fun processAudioBatch(
        files: List<SelectedFile>,
        config: AudioTaskConfig,
        workDir: File,
    ): ImageProcessor.BatchResult {
        val outputs = mutableListOf<OutputFileRecord>()
        val warnings = mutableListOf<String>()
        var totalIn = 0L
        var totalOut = 0L

        files.forEachIndexed { idx, file ->
            checkCancelled()
            val baseFrac = idx.toFloat() / files.size.coerceAtLeast(1)
            val spanFrac = 1f / files.size.coerceAtLeast(1)
            onProgress(baseFrac, "正在处理音频 ${idx + 1}/${files.size}：${file.displayName}")

            val cachedInput = StorageHelper.copyUriToCache(context, file, workDir, "aud_in$idx")
            try {
                totalIn += cachedInput.length()
                val info = MediaProbe.probeFile(cachedInput)
                val baseName = Formatters.baseName(file.displayName)

                when (config.mode) {
                    AudioMode.CONVERT -> {
                        val outFile = File(workDir, "${baseName}.${config.outputFormat.extension}")
                        val args =
                            buildAudioEncodeArgs(
                                cachedInput,
                                outFile,
                                config.outputFormat,
                                config.bitrateKbps,
                                config.sampleRate,
                                config.channels,
                            )
                        runFfmpegWithProgress(
                            args,
                            info.durationMs,
                            baseFrac,
                            spanFrac,
                            "正在转换音频：${file.displayName}",
                        )
                        val record =
                            saveOutput(
                                context,
                                outFile,
                                outFile.name,
                                config.outputFormat.mimeType,
                                OutputKind.AUDIO,
                                if (config.outputFormat.isLossless) "无损"
                                else "${config.bitrateKbps} kbps",
                            )
                        outputs.add(record.also(saved))
                        totalOut += record.sizeBytes
                        outFile.delete()
                    }

                    AudioMode.TARGET_SIZE -> {
                        val outFile =
                            File(workDir, "${baseName}_target.${config.outputFormat.extension}")
                        require(info.durationMs > 0) { "无法读取时长，请尝试直接转格式" }
                        val durationSec = (info.durationMs / 1000.0).coerceAtLeast(0.5)
                        if (config.outputFormat.isLossless) {
                            val args =
                                buildAudioEncodeArgs(
                                    cachedInput,
                                    outFile,
                                    config.outputFormat,
                                    0,
                                    config.sampleRate,
                                    config.channels,
                                )
                            runFfmpegWithProgress(
                                args,
                                info.durationMs,
                                baseFrac,
                                spanFrac,
                                "正在处理无损音频…",
                            )
                            if (outFile.length() > config.targetSizeBytes) {
                                warnings.add(
                                    "${file.displayName}：${config.outputFormat.label} 为无损格式，输出 ${Formatters.formatSize(outFile.length())} 无法压到目标大小，建议改用 AAC 或 Opus"
                                )
                            }
                            val record =
                                saveOutput(
                                    context,
                                    outFile,
                                    outFile.name,
                                    config.outputFormat.mimeType,
                                    OutputKind.AUDIO,
                                    "无损格式",
                                )
                            outputs.add(record.also(saved))
                            totalOut += record.sizeBytes
                            outFile.delete()
                        } else {
                            var kbps =
                                ((config.targetSizeBytes * 8.0 * 0.94 / durationSec) / 1000.0)
                                    .roundToInt()
                                    .coerceIn(16, 320)
                            val args =
                                buildAudioEncodeArgs(
                                    cachedInput,
                                    outFile,
                                    config.outputFormat,
                                    kbps,
                                    config.sampleRate,
                                    config.channels,
                                )
                            runFfmpegWithProgress(
                                args,
                                info.durationMs,
                                baseFrac,
                                spanFrac * 0.75f,
                                "正在按目标大小压缩 (${kbps} kbps)…",
                            )

                            if (outFile.length() > config.targetSizeBytes && kbps > 16) {
                                val nextKbps =
                                    (kbps * (config.targetSizeBytes * 0.90 / outFile.length()))
                                        .roundToInt()
                                        .coerceIn(12, kbps - 4)
                                outFile.delete()
                                val retryArgs =
                                    buildAudioEncodeArgs(
                                        cachedInput,
                                        outFile,
                                        config.outputFormat,
                                        nextKbps,
                                        config.sampleRate,
                                        config.channels,
                                    )
                                runFfmpegWithProgress(
                                    retryArgs,
                                    info.durationMs,
                                    baseFrac + spanFrac * 0.75f,
                                    spanFrac * 0.25f,
                                    "微调码率重试 (${nextKbps} kbps)…",
                                )
                                kbps = nextKbps
                            }
                            if (outFile.length() > config.targetSizeBytes) {
                                warnings.add(
                                    "${file.displayName}：已尽量压至 ${Formatters.formatSize(outFile.length())}，略大于目标 ${Formatters.formatSize(config.targetSizeBytes)}"
                                )
                            }
                            val record =
                                saveOutput(
                                    context,
                                    outFile,
                                    outFile.name,
                                    config.outputFormat.mimeType,
                                    OutputKind.AUDIO,
                                    "$kbps kbps",
                                )
                            outputs.add(record.also(saved))
                            totalOut += record.sizeBytes
                            outFile.delete()
                        }
                    }

                    AudioMode.SPLIT -> {
                        val segments =
                            computeSegments(
                                info,
                                config.splitMode,
                                config.startMs,
                                config.endMs,
                                config.segmentDurationSec,
                                config.segmentCount,
                                config.segmentMaxSizeBytes,
                                cachedInput.length(),
                            )
                        if (segments.isEmpty()) {
                            warnings.add("${file.displayName}：分段参数无效，已跳过")
                        } else {
                            val outExt =
                                if (config.losslessSplit) {
                                    Formatters.extension(file.displayName).ifEmpty {
                                        config.outputFormat.extension
                                    }
                                } else config.outputFormat.extension
                            val outMime = guessAudioMime(outExt)

                            segments.forEachIndexed { sIdx, (startMs, endMs) ->
                                checkCancelled()
                                val segDurMs = (endMs - startMs).coerceAtLeast(100L)
                                val segFile =
                                    File(
                                        workDir,
                                        "${baseName}_part${String.format(Locale.ROOT, "%02d", sIdx + 1)}.$outExt",
                                    )
                                val segStartFrac =
                                    baseFrac + spanFrac * (sIdx.toFloat() / segments.size)
                                val segSpanFrac = spanFrac / segments.size
                                val args =
                                    buildAudioSplitArgs(
                                        cachedInput,
                                        segFile,
                                        startMs,
                                        segDurMs,
                                        config,
                                    )
                                runFfmpegWithProgress(
                                    args,
                                    segDurMs,
                                    segStartFrac,
                                    segSpanFrac,
                                    "切分音频 ${sIdx + 1}/${segments.size}",
                                )
                                val record =
                                    saveOutput(
                                        context,
                                        segFile,
                                        segFile.name,
                                        outMime,
                                        OutputKind.AUDIO,
                                        "${Formatters.formatDuration(startMs)}-${Formatters.formatDuration(endMs)}",
                                    )
                                outputs.add(record.also(saved))
                                totalOut += record.sizeBytes
                                if (
                                    config.splitMode == SplitMode.BY_MAX_SIZE &&
                                        record.sizeBytes > config.segmentMaxSizeBytes
                                )
                                    warnings.add(
                                        "${record.name} 超过预计大小，实际为 ${Formatters.formatSize(record.sizeBytes)}"
                                    )
                                segFile.delete()
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                warnings.add("${file.displayName} 失败：${e.message ?: "未知错误"}")
            } finally {
                cachedInput.delete()
            }
        }

        return ImageProcessor.BatchResult(outputs, warnings, totalIn, totalOut)
    }

    private fun encodeVideoToTargetSize(
        input: File,
        output: File,
        info: MediaInfo,
        config: VideoTaskConfig,
        targetFormat: VideoOutputFormat,
        workDir: File,
        warnings: MutableList<String>,
    ): String {
        require(info.durationMs > 0) { "无法读取时长，请尝试直接转格式" }
        val durationSec = (info.durationMs / 1000.0).coerceAtLeast(0.5)
        val hasAudio = info.audioCodec.isNotEmpty()
        val targetBytes = config.targetSizeBytes.coerceAtLeast(256 * 1024L)
        val safeTotalBps = (targetBytes * 8.0 * 0.91) / durationSec
        val audioKbps =
            if (hasAudio) {
                min(config.audioBitrateKbps.toDouble(), max(48.0, safeTotalBps * 0.16 / 1000.0))
                    .roundToInt()
            } else 0
        var videoBps = max(60_000L, (safeTotalBps - audioKbps * 1000.0).toLong())
        val resolvedScale =
            chooseScaleForTarget(info, config.resolution, config.autoDownscaleForTarget, videoBps)
        if (resolvedScale != config.resolution && config.autoDownscaleForTarget) {
            warnings.add("目标码率偏低，已自动调整分辨率为 ${resolvedScale.label} 以保住基本清晰度")
        }

        // 可选硬编码快速尝试（单遍，若结果 <= 目标则直接收工！）
        if (
            config.preferHardwareEncoder &&
                (targetFormat == VideoOutputFormat.MP4_H264 ||
                    targetFormat == VideoOutputFormat.MP4_HEVC)
        ) {
            onProgress(0.06f, "尝试硬件加速压缩至目标大小…")
            val hwCfg = config.copy(outputFormat = targetFormat, resolution = resolvedScale)
            val ok =
                tryMedia3Convert(
                    input,
                    output,
                    info,
                    hwCfg,
                    targetBitrateBps = videoBps.coerceAtMost(100_000_000L).toInt(),
                )
            if (ok && output.exists() && output.length() in 1..targetBytes) {
                return "Media3 硬编 · ${videoBps / 1000} kbps"
            }
            if (ok && output.length() > targetBytes) {
                output.delete()
                onProgress(0.12f, "硬编码率略超，切换 2-pass 精确压制…")
            }
        }

        // 2-pass 精确压制（GPL libx264 / libx265）
        val passLog = File(workDir, "ff2pass_${System.nanoTime()}").absolutePath
        var usedKbps = (videoBps / 1000L).coerceAtLeast(60L)
        runTwoPassFfmpeg(
            input,
            output,
            info,
            config,
            targetFormat,
            resolvedScale,
            usedKbps,
            audioKbps,
            hasAudio,
            passLog,
            0.08f,
            0.72f,
        )

        // 若因容器开销略超目标，自动下调码率再跑一次
        if (output.exists() && output.length() > targetBytes) {
            val ratio = (targetBytes * 0.88) / output.length().toDouble()
            val retryKbps = (usedKbps * ratio).toLong().coerceAtLeast(45L)
            if (retryKbps < usedKbps) {
                output.delete()
                onProgress(0.82f, "体积微超，正在按 $retryKbps kbps 微调重压…")
                runTwoPassFfmpeg(
                    input,
                    output,
                    info,
                    config,
                    targetFormat,
                    resolvedScale,
                    retryKbps,
                    audioKbps,
                    hasAudio,
                    passLog,
                    0.82f,
                    0.14f,
                )
                usedKbps = retryKbps
            }
        }

        cleanPassLogs(passLog)
        if (output.exists() && output.length() > targetBytes) {
            warnings.add(
                "已尽量压至 ${Formatters.formatSize(output.length())}（略高于目标 ${Formatters.formatSize(targetBytes)}）"
            )
        }
        return "2-pass 精确压制 · ${usedKbps} kbps" +
            (if (resolvedScale != VideoResolutionPreset.ORIGINAL) " · ${resolvedScale.label}"
            else "")
    }

    private fun runTwoPassFfmpeg(
        input: File,
        output: File,
        info: MediaInfo,
        config: VideoTaskConfig,
        format: VideoOutputFormat,
        resolution: VideoResolutionPreset,
        videoKbps: Long,
        audioKbps: Int,
        hasAudio: Boolean,
        passLog: String,
        startFrac: Float,
        spanFrac: Float,
    ) {
        val vf = buildVideoFilter(info, resolution, config.fps)
        val isHevc = format == VideoOutputFormat.MP4_HEVC
        val encoder = if (isHevc) "libx265" else "libx264"

        val pass1 = mutableListOf("-y", "-i", input.absolutePath)
        if (vf.isNotEmpty()) {
            pass1.add("-vf")
            pass1.add(vf)
        }
        pass1.addAll(listOf("-c:v", encoder, "-b:v", "${videoKbps}k", "-preset", "medium"))
        if (isHevc) {
            pass1.addAll(listOf("-x265-params", "pass=1:stats=$passLog.log:no-info=1"))
        } else {
            pass1.addAll(listOf("-pass", "1", "-passlogfile", passLog))
        }
        pass1.addAll(listOf("-an", "-f", "null", "/dev/null"))
        runFfmpegWithProgress(
            pass1.toTypedArray(),
            info.durationMs,
            startFrac,
            spanFrac * 0.42f,
            "第 1/2 遍分析码率 (${videoKbps} kbps)…",
        )

        val pass2 = mutableListOf("-y", "-i", input.absolutePath)
        if (vf.isNotEmpty()) {
            pass2.add("-vf")
            pass2.add(vf)
        }
        pass2.addAll(listOf("-c:v", encoder, "-b:v", "${videoKbps}k", "-preset", "medium"))
        if (isHevc) {
            pass2.addAll(
                listOf("-x265-params", "pass=2:stats=$passLog.log:no-info=1", "-tag:v", "hvc1")
            )
        } else {
            pass2.addAll(
                listOf(
                    "-maxrate",
                    "${(videoKbps * 1.25).toLong()}k",
                    "-bufsize",
                    "${(videoKbps * 2.0).toLong()}k",
                    "-pass",
                    "2",
                    "-passlogfile",
                    passLog,
                    "-pix_fmt",
                    "yuv420p",
                )
            )
        }
        if (hasAudio) {
            pass2.addAll(listOf("-c:a", "aac", "-b:a", "${audioKbps}k"))
        } else {
            pass2.add("-an")
        }
        if (
            format == VideoOutputFormat.MP4_H264 ||
                format == VideoOutputFormat.MP4_HEVC ||
                format == VideoOutputFormat.MOV_H264
        ) {
            pass2.addAll(listOf("-movflags", "+faststart"))
        }
        pass2.add(output.absolutePath)
        runFfmpegWithProgress(
            pass2.toTypedArray(),
            info.durationMs,
            startFrac + spanFrac * 0.42f,
            spanFrac * 0.58f,
            "第 2/2 遍精确压制中…",
        )
    }

    private fun cleanPassLogs(prefix: String) {
        val base = File(prefix)
        val parent = base.parentFile ?: return
        parent.listFiles()?.forEach { f ->
            if (f.name.startsWith(base.name)) runCatching { f.delete() }
        }
    }

    @OptIn(UnstableApi::class)
    private fun tryMedia3Convert(
        input: File,
        output: File,
        info: MediaInfo,
        config: VideoTaskConfig,
        targetBitrateBps: Int,
    ): Boolean {
        if (!config.preferHardwareEncoder || config.fps.fps != 0) return false
        if (config.resolution != VideoResolutionPreset.ORIGINAL && info.rotation % 180 != 0)
            return false
        val videoMime =
            when (config.outputFormat) {
                VideoOutputFormat.MP4_H264 -> MimeTypes.VIDEO_H264
                VideoOutputFormat.MP4_HEVC -> MimeTypes.VIDEO_H265
                else -> return false
            }

        val latch = CountDownLatch(1)
        var succeeded = false
        var transformerRef: Transformer? = null

        mainHandler.post {
            try {
                val encoderFactoryBuilder = DefaultEncoderFactory.Builder(context)
                if (targetBitrateBps > 0) {
                    encoderFactoryBuilder.setRequestedVideoEncoderSettings(
                        VideoEncoderSettings.Builder().setBitrate(targetBitrateBps).build()
                    )
                }

                val transformer =
                    Transformer.Builder(context)
                        .setVideoMimeType(videoMime)
                        .setAudioMimeType(MimeTypes.AUDIO_AAC)
                        .setEncoderFactory(encoderFactoryBuilder.build())
                        .addListener(
                            object : Transformer.Listener {
                                override fun onCompleted(
                                    composition: Composition,
                                    exportResult: ExportResult,
                                ) {
                                    succeeded = true
                                    latch.countDown()
                                }

                                override fun onError(
                                    composition: Composition,
                                    exportResult: ExportResult,
                                    exportException: ExportException,
                                ) {
                                    succeeded = false
                                    latch.countDown()
                                }
                            }
                        )
                        .build()

                transformerRef = transformer
                activeTransformer.set(transformer)

                val videoEffects = mutableListOf<Effect>()
                if (config.resolution != VideoResolutionPreset.ORIGINAL) {
                    val maxLong = config.resolution.maxLongEdge
                    if (max(info.width, info.height) > maxLong) {
                        videoEffects.add(
                            run {
                                if (info.width >= info.height)
                                    Presentation.createForHeight(
                                        ((info.height.toDouble() * maxLong / info.width / 2)
                                                .roundToInt() * 2)
                                            .coerceAtLeast(2)
                                    )
                                else Presentation.createForHeight(maxLong)
                            }
                        )
                    }
                }

                val mediaItem = MediaItem.fromUri(Uri.fromFile(input))
                val editedItem =
                    EditedMediaItem.Builder(mediaItem)
                        .setEffects(Effects(emptyList(), videoEffects))
                        .build()

                transformer.start(editedItem, output.absolutePath)
            } catch (_: Exception) {
                succeeded = false
                latch.countDown()
            }
        }

        val progressHolder = ProgressHolder()
        while (!latch.await(300, TimeUnit.MILLISECONDS)) {
            if (isCancelled()) {
                cancelActive()
                throw CancellationException()
            }
            mainHandler.post {
                val t = transformerRef ?: return@post
                if (activeTransformer.get() !== t) return@post
                val state =
                    runCatching { t.getProgress(progressHolder) }
                        .getOrDefault(Transformer.PROGRESS_STATE_NOT_STARTED)
                if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                    onProgress(
                        0.05f + 0.85f * (progressHolder.progress / 100f),
                        "硬件加速处理中 ${progressHolder.progress}%…",
                    )
                }
            }
        }
        activeTransformer.set(null)
        checkCancelled()
        if (!succeeded && output.exists()) output.delete()
        return succeeded
    }

    private fun runFfmpegWithProgress(
        args: Array<String>,
        expectedDurationMs: Long,
        startFrac: Float,
        spanFrac: Float,
        message: String,
    ) {
        checkCancelled()
        val latch = CountDownLatch(1)
        var resultSession: FFmpegSession? = null

        val session =
            FFmpegKit.executeWithArgumentsAsync(
                arrayOf("-protocol_whitelist", "file,pipe") + args,
                { completed ->
                    resultSession = completed
                    latch.countDown()
                },
                { /* logs muted to avoid overhead */ },
                { stats ->
                    if (expectedDurationMs > 0 && stats.time > 0) {
                        val ratio =
                            (stats.time / expectedDurationMs.toDouble())
                                .coerceIn(0.0, 1.0)
                                .toFloat()
                        onProgress(
                            startFrac + spanFrac * ratio,
                            "$message (${(ratio * 100).roundToInt()}%)",
                        )
                    }
                },
            )
        activeFfmpegSession.set(session)

        while (!latch.await(250, TimeUnit.MILLISECONDS)) {
            if (isCancelled()) {
                cancelActive()
                throw CancellationException()
            }
        }
        activeFfmpegSession.set(null)

        val done = resultSession ?: session
        if (isCancelled() || ReturnCode.isCancel(done.returnCode)) {
            throw CancellationException()
        }
        if (!ReturnCode.isSuccess(done.returnCode)) {
            throw IllegalStateException("编码失败，请检查源文件、剩余空间，或改用兼容格式重试")
        }
    }

    private fun buildVideoConvertArgs(
        input: File,
        output: File,
        info: MediaInfo,
        config: VideoTaskConfig,
    ): Array<String> {
        val args = mutableListOf("-y", "-i", input.absolutePath)
        val vf = buildVideoFilter(info, config.resolution, config.fps)
        if (vf.isNotEmpty()) {
            args.addAll(listOf("-vf", vf))
        }
        when (config.outputFormat) {
            VideoOutputFormat.MP4_H264,
            VideoOutputFormat.MKV_H264,
            VideoOutputFormat.MOV_H264 -> {
                args.addAll(
                    listOf(
                        "-c:v",
                        "libx264",
                        "-crf",
                        config.crf.toString(),
                        "-preset",
                        "medium",
                        "-pix_fmt",
                        "yuv420p",
                        "-c:a",
                        "aac",
                        "-b:a",
                        "${config.audioBitrateKbps}k",
                    )
                )
                if (config.outputFormat != VideoOutputFormat.MKV_H264) {
                    args.addAll(listOf("-movflags", "+faststart"))
                }
            }
            VideoOutputFormat.MP4_HEVC -> {
                args.addAll(
                    listOf(
                        "-c:v",
                        "libx265",
                        "-crf",
                        config.crf.toString(),
                        "-preset",
                        "medium",
                        "-tag:v",
                        "hvc1",
                        "-c:a",
                        "aac",
                        "-b:a",
                        "${config.audioBitrateKbps}k",
                        "-movflags",
                        "+faststart",
                    )
                )
            }
            VideoOutputFormat.WEBM_VP9 -> {
                args.addAll(
                    listOf(
                        "-c:v",
                        "libvpx-vp9",
                        "-crf",
                        (config.crf + 6).coerceAtMost(50).toString(),
                        "-b:v",
                        "0",
                        "-row-mt",
                        "1",
                        "-c:a",
                        "libopus",
                        "-b:a",
                        "128k",
                    )
                )
            }
            else -> {}
        }
        args.add(output.absolutePath)
        return args.toTypedArray()
    }

    private fun buildExtractAudioArgs(
        input: File,
        output: File,
        config: VideoTaskConfig,
    ): Array<String> {
        val args = mutableListOf("-y", "-i", input.absolutePath, "-vn")
        when (config.outputFormat) {
            VideoOutputFormat.EXTRACT_MP3 ->
                args.addAll(listOf("-c:a", "libmp3lame", "-b:a", "${config.audioBitrateKbps}k"))
            VideoOutputFormat.EXTRACT_AAC ->
                args.addAll(listOf("-c:a", "aac", "-b:a", "${config.audioBitrateKbps}k"))
            VideoOutputFormat.EXTRACT_FLAC -> args.addAll(listOf("-c:a", "flac"))
            VideoOutputFormat.EXTRACT_WAV -> args.addAll(listOf("-c:a", "pcm_s16le"))
            else -> args.addAll(listOf("-c:a", "aac", "-b:a", "192k"))
        }
        args.add(output.absolutePath)
        return args.toTypedArray()
    }

    private fun buildSplitArgs(
        input: File,
        output: File,
        startMs: Long,
        durationMs: Long,
        lossless: Boolean,
        videoFormat: VideoOutputFormat,
        crf: Int,
    ): Array<String> {
        val startStr = String.format(Locale.US, "%.3f", startMs / 1000.0)
        val durStr = String.format(Locale.US, "%.3f", durationMs / 1000.0)
        val args = mutableListOf("-y")
        if (lossless) {
            args.addAll(
                listOf(
                    "-ss",
                    startStr,
                    "-i",
                    input.absolutePath,
                    "-t",
                    durStr,
                    "-c",
                    "copy",
                    "-avoid_negative_ts",
                    "make_zero",
                )
            )
        } else {
            args.addAll(listOf("-ss", startStr, "-i", input.absolutePath, "-t", durStr))
            when (videoFormat) {
                VideoOutputFormat.MP4_HEVC ->
                    args.addAll(
                        listOf(
                            "-c:v",
                            "libx265",
                            "-crf",
                            crf.toString(),
                            "-preset",
                            "medium",
                            "-tag:v",
                            "hvc1",
                            "-c:a",
                            "aac",
                            "-b:a",
                            "128k",
                        )
                    )
                else ->
                    args.addAll(
                        listOf(
                            "-c:v",
                            "libx264",
                            "-crf",
                            crf.toString(),
                            "-preset",
                            "medium",
                            "-pix_fmt",
                            "yuv420p",
                            "-c:a",
                            "aac",
                            "-b:a",
                            "128k",
                        )
                    )
            }
            if (videoFormat != VideoOutputFormat.MKV_H264)
                args.addAll(listOf("-movflags", "+faststart"))
        }
        args.add(output.absolutePath)
        return args.toTypedArray()
    }

    private fun buildAudioEncodeArgs(
        input: File,
        output: File,
        format: AudioOutputFormat,
        bitrateKbps: Int,
        sampleRate: Int,
        channels: Int,
    ): Array<String> {
        val args = mutableListOf("-y", "-i", input.absolutePath, "-vn")
        if (sampleRate > 0) args.addAll(listOf("-ar", sampleRate.toString()))
        if (channels in 1..2) args.addAll(listOf("-ac", channels.toString()))
        when (format) {
            AudioOutputFormat.AAC -> args.addAll(listOf("-c:a", "aac", "-b:a", "${bitrateKbps}k"))
            AudioOutputFormat.MP3 ->
                args.addAll(listOf("-c:a", "libmp3lame", "-b:a", "${bitrateKbps}k"))
            AudioOutputFormat.OPUS ->
                args.addAll(listOf("-c:a", "libopus", "-b:a", "${bitrateKbps}k"))
            AudioOutputFormat.FLAC -> args.addAll(listOf("-c:a", "flac"))
            AudioOutputFormat.WAV -> args.addAll(listOf("-c:a", "pcm_s16le"))
        }
        args.add(output.absolutePath)
        return args.toTypedArray()
    }

    private fun buildAudioSplitArgs(
        input: File,
        output: File,
        startMs: Long,
        durationMs: Long,
        config: AudioTaskConfig,
    ): Array<String> {
        val startStr = String.format(Locale.US, "%.3f", startMs / 1000.0)
        val durStr = String.format(Locale.US, "%.3f", durationMs / 1000.0)
        return if (config.losslessSplit) {
            arrayOf(
                "-y",
                "-ss",
                startStr,
                "-i",
                input.absolutePath,
                "-t",
                durStr,
                "-c",
                "copy",
                output.absolutePath,
            )
        } else {
            val base =
                buildAudioEncodeArgs(
                    input,
                    output,
                    config.outputFormat,
                    config.bitrateKbps,
                    config.sampleRate,
                    config.channels,
                )
            val inserted =
                mutableListOf("-y", "-ss", startStr, "-i", input.absolutePath, "-t", durStr)
            inserted.addAll(base.drop(3))
            inserted.toTypedArray()
        }
    }

    private fun buildVideoFilter(
        info: MediaInfo,
        resolution: VideoResolutionPreset,
        fps: com.pocketmedia.tool.model.VideoFpsPreset,
    ): String {
        val filters = mutableListOf<String>()
        if (resolution != VideoResolutionPreset.ORIGINAL) {
            val m = resolution.maxLongEdge
            // 保持宽高比且长边不超过 maxLongEdge，宽高强制为偶数
            filters.add("scale='if(gte(iw,ih),min(iw,$m),-2)':'if(gte(iw,ih),-2,min(ih,$m))'")
        }
        if (
            resolution != VideoResolutionPreset.ORIGINAL ||
                info.width % 2 != 0 ||
                info.height % 2 != 0
        ) {
            filters.add("pad=ceil(iw/2)*2:ceil(ih/2)*2")
        }
        if (fps.fps > 0 && (info.fps <= 0.0 || info.fps > fps.fps + 0.5)) {
            filters.add("fps=${fps.fps}")
        }
        return filters.joinToString(",")
    }

    private fun chooseScaleForTarget(
        info: MediaInfo,
        requested: VideoResolutionPreset,
        autoDownscale: Boolean,
        videoBps: Long,
    ): VideoResolutionPreset {
        if (requested != VideoResolutionPreset.ORIGINAL || !autoDownscale) return requested
        val longEdge = max(info.width, info.height)
        return when {
            videoBps < 900_000L && longEdge > 854 -> VideoResolutionPreset.P480
            videoBps < 2_000_000L && longEdge > 1280 -> VideoResolutionPreset.P720
            videoBps < 4_500_000L && longEdge > 1920 -> VideoResolutionPreset.P1080
            else -> VideoResolutionPreset.ORIGINAL
        }
    }

    private fun guessVideoMime(ext: String): String =
        when (ext.lowercase(Locale.US)) {
            "mp4",
            "m4v" -> "video/mp4"
            "mov" -> "video/quicktime"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "avi" -> "video/x-msvideo"
            "3gp" -> "video/3gpp"
            else -> "video/mp4"
        }

    private fun guessAudioMime(ext: String): String =
        when (ext.lowercase(Locale.US)) {
            "mp3" -> "audio/mpeg"
            "m4a",
            "aac" -> "audio/mp4"
            "ogg",
            "opus" -> "audio/ogg"
            "flac" -> "audio/flac"
            "wav" -> "audio/wav"
            else -> "audio/mp4"
        }

    private fun saveOutput(
        context: Context,
        sourceFile: File,
        desiredName: String,
        mimeType: String,
        kind: OutputKind,
        note: String = "",
    ): OutputFileRecord {
        checkCancelled()
        return StorageHelper.saveToGalleryOrMusic(
            context,
            sourceFile,
            desiredName,
            mimeType,
            kind,
            note,
        )
    }

    private fun checkCancelled() {
        if (isCancelled()) throw CancellationException()
    }
}
