package com.pocketmedia.tool.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import com.pocketmedia.tool.model.Formatters
import com.pocketmedia.tool.model.ImageMode
import com.pocketmedia.tool.model.ImageTaskConfig
import com.pocketmedia.tool.model.OutputFileRecord
import com.pocketmedia.tool.model.OutputImageFormat
import com.pocketmedia.tool.model.OutputKind
import com.pocketmedia.tool.model.RawDecodeMode
import com.pocketmedia.tool.model.RawTaskConfig
import com.pocketmedia.tool.model.SelectedFile
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

class ImageProcessor(
    private val context: Context,
    private val isCancelled: () -> Boolean,
    private val onProgress: (progress: Float, message: String) -> Unit,
    private val saved: (OutputFileRecord) -> Unit,
) {
    data class BatchResult(
        val outputs: List<OutputFileRecord>,
        val warnings: List<String>,
        val inputBytes: Long,
        val outputBytes: Long,
    )

    fun processImageBatch(
        files: List<SelectedFile>,
        config: ImageTaskConfig,
        workDir: File,
    ): BatchResult {
        val outputs = mutableListOf<OutputFileRecord>()
        val warnings = mutableListOf<String>()
        val totalInputBytes = files.sumOf { it.sizeBytes }
        var totalOutputBytes = 0L

        files.forEachIndexed { index, file ->
            checkCancelled()
            val baseProgress = index.toFloat() / files.size.coerceAtLeast(1)
            onProgress(baseProgress, "正在处理图片 ${index + 1}/${files.size}：${file.displayName}")

            val cachedInput = StorageHelper.copyUriToCache(context, file, workDir, "img$index")
            try {
                val decoded = decodeStandardImage(cachedInput, workDir)
                var bitmap = decoded.bitmap
                if (decoded.note.isNotEmpty()) warnings.add("${file.displayName}：${decoded.note}")

                try {
                    val baseName = Formatters.baseName(file.displayName)
                    if (config.mode == ImageMode.SLICE_LONG) {
                        val tiles = imageRanges(bitmap.width, bitmap.height, config)
                        tiles.forEachIndexed { tIdx, rows ->
                            checkCancelled()
                            val tile =
                                Bitmap.createBitmap(
                                    bitmap,
                                    0,
                                    rows.first,
                                    bitmap.width,
                                    rows.count(),
                                )
                            val partProgress =
                                baseProgress + ((tIdx + 1f) / tiles.size) / files.size
                            onProgress(
                                partProgress,
                                "切分保存 ${file.displayName} (${tIdx + 1}/${tiles.size})",
                            )
                            try {
                                val result =
                                    encodeWithOptionalTarget(
                                        bitmap = tile,
                                        format = config.outputFormat,
                                        baseQuality = config.quality,
                                        enableTargetSize = config.enableTargetSize,
                                        targetSizeBytes = config.targetSizeBytes,
                                        maxLongEdge = 0,
                                        sourceForExif = if (config.keepExif) cachedInput else null,
                                        keepGps = config.keepGps,
                                        workDir = workDir,
                                    )
                                if (result.warning.isNotEmpty()) {
                                    warnings.add("${baseName}_part${tIdx + 1}：${result.warning}")
                                }
                                val outName =
                                    "${baseName}_part${String.format(java.util.Locale.ROOT, "%02d", tIdx + 1)}.${result.actualFormat.extension}"
                                val record =
                                    saveOutput(
                                        context = context,
                                        sourceFile = result.file,
                                        desiredName = outName,
                                        mimeType = result.actualFormat.mimeType,
                                        kind = OutputKind.IMAGE,
                                        note = result.note,
                                    )
                                outputs.add(record.also(saved))
                                totalOutputBytes += record.sizeBytes
                                result.file.delete()
                            } finally {
                                if (tile !== bitmap && !tile.isRecycled) tile.recycle()
                            }
                        }
                    } else {
                        val result =
                            encodeWithOptionalTarget(
                                bitmap = bitmap,
                                format = config.outputFormat,
                                baseQuality = config.quality,
                                enableTargetSize = config.enableTargetSize,
                                targetSizeBytes = config.targetSizeBytes,
                                maxLongEdge = config.maxLongEdge,
                                sourceForExif = if (config.keepExif) cachedInput else null,
                                keepGps = config.keepGps,
                                workDir = workDir,
                            )
                        if (result.warning.isNotEmpty()) {
                            warnings.add("${file.displayName}：${result.warning}")
                        }
                        val outName = "${baseName}.${result.actualFormat.extension}"
                        val record =
                            saveOutput(
                                context = context,
                                sourceFile = result.file,
                                desiredName = outName,
                                mimeType = result.actualFormat.mimeType,
                                kind = OutputKind.IMAGE,
                                note = result.note,
                            )
                        outputs.add(record.also(saved))
                        totalOutputBytes += record.sizeBytes
                        result.file.delete()
                    }
                } finally {
                    if (!bitmap.isRecycled) bitmap.recycle()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                warnings.add("${file.displayName} 处理失败：${e.message ?: "未知错误"}")
            } finally {
                cachedInput.delete()
            }
        }

        return BatchResult(outputs, warnings, totalInputBytes, totalOutputBytes)
    }

    fun processRawBatch(
        files: List<SelectedFile>,
        config: RawTaskConfig,
        workDir: File,
    ): BatchResult {
        val outputs = mutableListOf<OutputFileRecord>()
        val warnings = mutableListOf<String>()
        val totalInputBytes = files.sumOf { it.sizeBytes }
        var totalOutputBytes = 0L

        files.forEachIndexed { index, file ->
            checkCancelled()
            val baseProgress = index.toFloat() / files.size.coerceAtLeast(1)
            onProgress(baseProgress, "正在解析 RAW ${index + 1}/${files.size}：${file.displayName}")

            val cachedRaw = StorageHelper.copyUriToCache(context, file, workDir, "raw$index")
            try {
                val baseName = Formatters.baseName(file.displayName)
                var handled = false
                var decodeNote = ""

                // 模式：极速提取内嵌 JPEG 预览
                if (config.decodeMode == RawDecodeMode.EMBEDDED_FIRST && RawNative.isLoaded) {
                    val thumbFile = File(workDir, "thumb_${System.nanoTime()}.jpg")
                    val rc =
                        RawNative.nativeExtractEmbeddedJpeg(
                            cachedRaw.absolutePath,
                            thumbFile.absolutePath,
                            1000,
                        )
                    if (rc == 0 && thumbFile.exists() && thumbFile.length() > 10_000L) {
                        // Re-encode embedded previews so existing GPS and camera tags cannot bypass
                        // privacy settings.
                        val thumbBitmap =
                            runCatching { decodeStandardImage(thumbFile, workDir).bitmap }
                                .getOrNull()
                        thumbFile.delete()
                        if (thumbBitmap != null) {
                            try {
                                val result =
                                    encodeWithOptionalTarget(
                                        bitmap = thumbBitmap,
                                        format = config.outputFormat,
                                        baseQuality = config.quality,
                                        enableTargetSize = config.enableTargetSize,
                                        targetSizeBytes = config.targetSizeBytes,
                                        maxLongEdge = config.maxLongEdge,
                                        sourceForExif = if (config.keepExif) cachedRaw else null,
                                        keepGps = config.keepGps,
                                        workDir = workDir,
                                    )
                                val outName = "${baseName}_preview.${result.actualFormat.extension}"
                                val record =
                                    saveOutput(
                                        context = context,
                                        sourceFile = result.file,
                                        desiredName = outName,
                                        mimeType = result.actualFormat.mimeType,
                                        kind = OutputKind.IMAGE,
                                        note = ("内嵌预览 · " + result.note).trim(' ', '·'),
                                    )
                                outputs.add(record.also(saved))
                                totalOutputBytes += record.sizeBytes
                                result.file.delete()
                                if (result.warning.isNotEmpty())
                                    warnings.add("${file.displayName}：${result.warning}")
                                handled = true
                            } finally {
                                if (!thumbBitmap.isRecycled) thumbBitmap.recycle()
                            }
                        }
                    } else {
                        thumbFile.delete()
                        decodeNote = "无高清内嵌预览，已自动完整显影"
                    }
                }

                if (!handled) {
                    checkCancelled()
                    onProgress(
                        baseProgress + 0.35f / files.size.coerceAtLeast(1),
                        "LibRaw 显影解码 ${index + 1}/${files.size}：${file.displayName}",
                    )
                    var bitmap: Bitmap? = null
                    var usedEngine = "LibRaw 0.22.3"
                    var lastLibRawErr = 0

                    if (RawNative.isLoaded) {
                        val err = IntArray(1)
                        bitmap =
                            RawNative.nativeDecodeToBitmap(
                                cachedRaw.absolutePath,
                                config.autoEnhance,
                                config.halfSize,
                                config.useCameraWb,
                                err,
                            )
                        lastLibRawErr = err[0]

                        // 内存紧张自动回退半尺寸
                        if (bitmap == null && !config.halfSize && lastLibRawErr == -1011) {
                            warnings.add("${file.displayName}：内存不足，已自动使用半尺寸模式解码")
                            bitmap =
                                RawNative.nativeDecodeToBitmap(
                                    cachedRaw.absolutePath,
                                    config.autoEnhance,
                                    true,
                                    config.useCameraWb,
                                    err,
                                )
                            lastLibRawErr = err[0]
                            usedEngine = "LibRaw (半尺寸)"
                        }
                    }

                    // 兜底：部分新手机 DNG 1.7 (JPEG XL 压缩) LibRaw 独立版不支持，尝试系统 ImageDecoder 解码
                    if (bitmap == null) {
                        onProgress(
                            baseProgress + 0.55f / files.size.coerceAtLeast(1),
                            "尝试系统解码器兜底：${file.displayName}",
                        )
                        bitmap =
                            runCatching {
                                    decodeStandardImage(cachedRaw, workDir, allowFfmpeg = false)
                                        .bitmap
                                }
                                .getOrNull()
                        if (bitmap != null) {
                            usedEngine = "系统 DNG 解码器"
                            warnings.add(
                                "${file.displayName}：LibRaw 未能直接解开（${RawNative.errorMessage(lastLibRawErr)}），已切换系统解码器完成转换"
                            )
                        }
                    }

                    if (bitmap == null) {
                        throw IllegalStateException(
                            "RAW 解码失败：${RawNative.errorMessage(lastLibRawErr)}（如为极新的 JPEG XL 压缩 DNG，当前系统解码器暂不支持）"
                        )
                    }

                    try {
                        val result =
                            encodeWithOptionalTarget(
                                bitmap = bitmap,
                                format = config.outputFormat,
                                baseQuality = config.quality,
                                enableTargetSize = config.enableTargetSize,
                                targetSizeBytes = config.targetSizeBytes,
                                maxLongEdge = config.maxLongEdge,
                                sourceForExif = if (config.keepExif) cachedRaw else null,
                                keepGps = config.keepGps,
                                workDir = workDir,
                            )
                        if (result.warning.isNotEmpty())
                            warnings.add("${file.displayName}：${result.warning}")
                        val noteParts =
                            listOf(usedEngine, decodeNote, result.note).filter { it.isNotBlank() }
                        val outName = "${baseName}_raw.${result.actualFormat.extension}"
                        val record =
                            saveOutput(
                                context = context,
                                sourceFile = result.file,
                                desiredName = outName,
                                mimeType = result.actualFormat.mimeType,
                                kind = OutputKind.IMAGE,
                                note = noteParts.joinToString(" · "),
                            )
                        outputs.add(record.also(saved))
                        totalOutputBytes += record.sizeBytes
                        result.file.delete()
                    } finally {
                        if (!bitmap.isRecycled) bitmap.recycle()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                warnings.add("${file.displayName} 失败：${e.message ?: "未知错误"}")
            } finally {
                cachedRaw.delete()
            }
        }

        return BatchResult(outputs, warnings, totalInputBytes, totalOutputBytes)
    }

    private data class DecodedBitmap(val bitmap: Bitmap, val note: String = "")

    private fun decodeStandardImage(
        file: File,
        workDir: File,
        allowFfmpeg: Boolean = true,
    ): DecodedBitmap {
        val primary =
            runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        val source = ImageDecoder.createSource(file)
                        ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                            decoder.isMutableRequired = false
                        }
                    } else {
                        val raw =
                            BitmapFactory.decodeFile(file.absolutePath)
                                ?: throw IllegalStateException("BitmapFactory 解码失败")
                        applyExifOrientation(raw, ExifHelper.readOrientation(file))
                    }
                }
                .getOrNull()

        if (primary != null) return DecodedBitmap(primary)

        if (!allowFfmpeg) {
            throw IllegalStateException("系统图片解码器无法读取此文件")
        }

        // FFmpeg 兜底（处理冷门 TIFF / AVIF / 特殊 HEIC 等）
        val tmpPng = File(workDir, "ffdec_${System.nanoTime()}.png")
        val args = arrayOf("-y", "-i", file.absolutePath, "-frames:v", "1", tmpPng.absolutePath)
        val session =
            FFmpegKit.executeWithArguments(arrayOf("-protocol_whitelist", "file,pipe") + args)
        if (
            !ReturnCode.isSuccess(session.returnCode) || !tmpPng.exists() || tmpPng.length() == 0L
        ) {
            tmpPng.delete()
            throw IllegalStateException("无法解码该图片格式")
        }
        val bmp = BitmapFactory.decodeFile(tmpPng.absolutePath)
        tmpPng.delete()
        if (bmp == null) throw IllegalStateException("FFmpeg 解码输出读取失败")
        return DecodedBitmap(bmp, "经 FFmpeg 解码")
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }

    private data class EncodeResult(
        val file: File,
        val actualFormat: OutputImageFormat,
        val note: String,
        val warning: String = "",
    )

    private fun encodeWithOptionalTarget(
        bitmap: Bitmap,
        format: OutputImageFormat,
        baseQuality: Int,
        enableTargetSize: Boolean,
        targetSizeBytes: Long,
        maxLongEdge: Int,
        sourceForExif: File?,
        keepGps: Boolean,
        workDir: File,
    ): EncodeResult {
        var working = if (maxLongEdge > 0) scaleToMaxEdge(bitmap, maxLongEdge) else bitmap
        var ownsWorking = working !== bitmap
        var actualFormat = format
        var warning = ""

        try {
            // 若目标格式是 AVIF，先探测能否用 FFmpeg 编码，否则平滑回退 WebP
            val tempOut = File(workDir, "out_${System.nanoTime()}.${actualFormat.extension}")
            val exifReserve =
                if (
                    sourceForExif != null &&
                        (actualFormat == OutputImageFormat.JPEG ||
                            actualFormat == OutputImageFormat.WEBP)
                ) {
                    18 * 1024L
                } else 0L
            val effectiveTarget =
                if (enableTargetSize) {
                    (targetSizeBytes - exifReserve).coerceAtLeast(16 * 1024L)
                } else Long.MAX_VALUE

            var chosenQuality = baseQuality.coerceIn(10, 100)
            var scaleStep = 0

            val encodeOk = writeImage(working, actualFormat, chosenQuality, tempOut, workDir)
            if (!encodeOk && actualFormat == OutputImageFormat.AVIF) {
                tempOut.delete()
                warning = "当前内置编码器不支持 AVIF 编码，已自动转为 WebP"
                return encodeWithOptionalTarget(
                        bitmap = bitmap,
                        format = OutputImageFormat.WEBP,
                        baseQuality = baseQuality,
                        enableTargetSize = enableTargetSize,
                        targetSizeBytes = targetSizeBytes,
                        maxLongEdge = maxLongEdge,
                        sourceForExif = sourceForExif,
                        keepGps = keepGps,
                        workDir = workDir,
                    )
                    .copy(warning = warning)
            }

            if (!encodeOk) {
                throw IllegalStateException("图片编码失败")
            }

            if (enableTargetSize && tempOut.length() > effectiveTarget) {
                if (actualFormat.supportsLossyQuality) {
                    // 1) 原尺寸质量二分搜索 [32..baseQuality]
                    var bestQ =
                        binarySearchQuality(
                            working = working,
                            format = actualFormat,
                            minQ = 32,
                            maxQ = baseQuality.coerceIn(33, 98),
                            targetBytes = effectiveTarget,
                            outFile = tempOut,
                            workDir = workDir,
                        )

                    // 2) 若质量降到 32 仍超标，逐步等比缩小分辨率再二分
                    while (tempOut.length() > effectiveTarget && scaleStep < 10) {
                        checkCancelled()
                        val longEdge = max(working.width, working.height)
                        if (longEdge <= 320) break
                        val nextLong = (longEdge * 0.80f).roundToInt().coerceAtLeast(320)
                        val nextBmp = scaleToMaxEdge(working, nextLong)
                        if (ownsWorking && working !== bitmap && !working.isRecycled)
                            working.recycle()
                        working = nextBmp
                        ownsWorking = working !== bitmap
                        scaleStep++

                        bestQ =
                            binarySearchQuality(
                                working = working,
                                format = actualFormat,
                                minQ = 30,
                                maxQ = minOf(baseQuality, 85),
                                targetBytes = effectiveTarget,
                                outFile = tempOut,
                                workDir = workDir,
                            )
                    }

                    // 3) 极限兜底：允许把质量降到 15
                    if (tempOut.length() > effectiveTarget) {
                        bestQ =
                            binarySearchQuality(
                                working = working,
                                format = actualFormat,
                                minQ = 15,
                                maxQ = 30,
                                targetBytes = effectiveTarget,
                                outFile = tempOut,
                                workDir = workDir,
                            )
                    }
                    chosenQuality = bestQ
                } else {
                    // PNG 无损：只能缩分辨率逼近目标
                    while (tempOut.length() > effectiveTarget && scaleStep < 12) {
                        checkCancelled()
                        val longEdge = max(working.width, working.height)
                        if (longEdge <= 256) break
                        val nextLong = (longEdge * 0.82f).roundToInt().coerceAtLeast(256)
                        val nextBmp = scaleToMaxEdge(working, nextLong)
                        if (ownsWorking && working !== bitmap && !working.isRecycled)
                            working.recycle()
                        working = nextBmp
                        ownsWorking = working !== bitmap
                        scaleStep++
                        writeImage(working, actualFormat, 100, tempOut, workDir)
                    }
                    if (scaleStep > 0) {
                        warning = "PNG 为无损格式，已缩小分辨率至 ${working.width}×${working.height} 以逼近目标大小"
                    }
                }
            }

            // 复制 EXIF（JPEG / WebP）
            if (
                sourceForExif != null &&
                    (actualFormat == OutputImageFormat.JPEG ||
                        actualFormat == OutputImageFormat.WEBP)
            ) {
                ExifHelper.copyMetadata(
                    sourceForExif,
                    tempOut,
                    keepGps,
                    working.width,
                    working.height,
                )
                // 若加上 EXIF 后刚好超过目标体积，再微降一档质量重写
                if (
                    enableTargetSize &&
                        tempOut.length() > targetSizeBytes &&
                        actualFormat.supportsLossyQuality
                ) {
                    val lowerQ = (chosenQuality - 6).coerceAtLeast(12)
                    writeImage(working, actualFormat, lowerQ, tempOut, workDir)
                    ExifHelper.copyMetadata(
                        sourceForExif,
                        tempOut,
                        keepGps,
                        working.width,
                        working.height,
                    )
                    chosenQuality = lowerQ
                }
            }

            if (enableTargetSize && tempOut.length() > targetSizeBytes) {
                warning =
                    "已尽量压至 ${Formatters.formatSize(tempOut.length())}（略高于目标 ${Formatters.formatSize(targetSizeBytes)}）"
            }

            val note = buildString {
                append("${working.width}×${working.height}")
                if (actualFormat.supportsLossyQuality) append(" · Q=$chosenQuality")
                if (scaleStep > 0) append(" · 自动缩放")
            }

            return EncodeResult(
                file = tempOut,
                actualFormat = actualFormat,
                note = note,
                warning = warning,
            )
        } finally {
            if (ownsWorking && working !== bitmap && !working.isRecycled) {
                working.recycle()
            }
        }
    }

    private fun binarySearchQuality(
        working: Bitmap,
        format: OutputImageFormat,
        minQ: Int,
        maxQ: Int,
        targetBytes: Long,
        outFile: File,
        workDir: File,
    ): Int {
        var low = minQ
        var high = maxQ
        var bestFitQ = -1
        val probeFile = File(workDir, "probe_${System.nanoTime()}.${format.extension}")
        try {
            while (low <= high) {
                checkCancelled()
                val mid = (low + high) / 2
                if (!writeImage(working, format, mid, probeFile, workDir)) {
                    break
                }
                if (probeFile.length() <= targetBytes) {
                    bestFitQ = mid
                    probeFile.copyTo(outFile, overwrite = true)
                    low = mid + 1
                } else {
                    high = mid - 1
                }
            }
            if (bestFitQ < 0) {
                // 连最低质量也大于目标，先保留 minQ 结果等待外层缩分辨率
                writeImage(working, format, minQ, outFile, workDir)
                return minQ
            }
            return bestFitQ
        } finally {
            probeFile.delete()
        }
    }

    private fun writeImage(
        bitmap: Bitmap,
        format: OutputImageFormat,
        quality: Int,
        outFile: File,
        workDir: File,
    ): Boolean {
        val q = quality.coerceIn(1, 100)
        return when (format) {
            OutputImageFormat.JPEG -> {
                FileOutputStream(outFile).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, q, out)
                }
            }
            OutputImageFormat.PNG -> {
                FileOutputStream(outFile).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
            }
            OutputImageFormat.WEBP -> {
                val compressFormat =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        Bitmap.CompressFormat.WEBP_LOSSY
                    } else {
                        @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP
                    }
                FileOutputStream(outFile).use { out -> bitmap.compress(compressFormat, q, out) }
            }
            OutputImageFormat.AVIF -> {
                val tmpPng = File(workDir, "avif_in_${System.nanoTime()}.png")
                try {
                    FileOutputStream(tmpPng).use { out ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                    }
                    // q=100 -> crf=10, q=50 -> crf=38, q=15 -> crf=56
                    val crf = (63 - (q * 0.53f)).roundToInt().coerceIn(8, 58)
                    val args =
                        arrayOf(
                            "-y",
                            "-i",
                            tmpPng.absolutePath,
                            "-c:v",
                            "libaom-av1",
                            "-still-picture",
                            "1",
                            "-crf",
                            crf.toString(),
                            "-b:v",
                            "0",
                            "-cpu-used",
                            "6",
                            outFile.absolutePath,
                        )
                    val session =
                        FFmpegKit.executeWithArguments(
                            arrayOf("-protocol_whitelist", "file,pipe") + args
                        )
                    ReturnCode.isSuccess(session.returnCode) &&
                        outFile.exists() &&
                        outFile.length() > 0L
                } finally {
                    tmpPng.delete()
                }
            }
        }
    }

    private fun scaleToMaxEdge(bitmap: Bitmap, maxLongEdge: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        val longEdge = max(w, h)
        if (longEdge <= maxLongEdge || maxLongEdge <= 0) return bitmap
        val ratio = maxLongEdge.toFloat() / longEdge.toFloat()
        val newW = (w * ratio).roundToInt().coerceAtLeast(1)
        val newH = (h * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, newW, newH, true)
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

class CancellationException : RuntimeException("任务已取消")
