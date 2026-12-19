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
import com.pocketmedia.tool.model.Grade
import com.pocketmedia.tool.model.ImageMode
import com.pocketmedia.tool.model.ImageTaskConfig
import com.pocketmedia.tool.model.Look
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
                val decoded =
                    decodeRaw(cachedRaw, workDir, config) {
                        warnings.add("${file.displayName}：$it")
                    }
                val bitmap = decoded.bitmap
                try {
                    checkCancelled()
                    val grade =
                        if (config.decodeMode == RawDecodeMode.EMBEDDED_FIRST) Grade()
                        else config.grade
                    val resolved =
                        grade.resolve(if (grade.look == Look.CAMERA) sonyStyle(cachedRaw) else null)
                    if (grade.look == Look.CAMERA && resolved == Look.NONE)
                        warnings.add("${file.displayName}：无法匹配机内风格，已用原色转换")
                    val ev =
                        if (config.decodeMode == RawDecodeMode.AUTO_DEVELOP) config.exposureTenths
                        else 0
                    if (ev != 0 && !decoded.libRaw)
                        check(RawNative.isLoaded && RawNative.nativeExposure(bitmap, ev, false)) {
                            "无法调整曝光"
                        }
                    val graded = applyGrade(bitmap, grade, resolved)
                    checkCancelled()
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
                    val note =
                        listOf(
                                decoded.note,
                                if (ev != 0) evLabel(ev) else "",
                                if (graded) "${resolved.title} · ${grade.strength}%" else "",
                                result.note,
                            )
                            .filter { it.isNotBlank() }
                            .joinToString(" · ")
                    val suffix = if (decoded.embedded) "preview" else "raw"
                    val record =
                        saveOutput(
                            context,
                            result.file,
                            "${baseName}_$suffix.${result.actualFormat.extension}",
                            result.actualFormat.mimeType,
                            OutputKind.IMAGE,
                            note,
                        )
                    outputs.add(record.also(saved))
                    totalOutputBytes += record.sizeBytes
                    result.file.delete()
                } finally {
                    if (!bitmap.isRecycled) bitmap.recycle()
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

    private data class DecodedBitmap(
        val bitmap: Bitmap,
        val note: String = "",
        val embedded: Boolean = false,
        val libRaw: Boolean = false,
    )

    internal data class RawPreview(
        val image: Bitmap,
        val camera: String,
        val style: String?,
        val source: String,
        val native: Boolean,
    )

    internal fun preview(file: SelectedFile, config: RawTaskConfig): RawPreview {
        val dir = StorageHelper.createWorkDir(context, "preview_${java.util.UUID.randomUUID()}")
        try {
            val raw = StorageHelper.copyUriToCache(context, file, dir)
            checkCancelled()
            val info = RawNative.inspect(raw.absolutePath)
            val style = sonyStyle(raw)
            val decoded =
                decodeRaw(
                    raw,
                    dir,
                    config.copy(halfSize = true, exposureTenths = 0),
                    preview = true,
                ) {}
            val full = decoded.bitmap
            val scale = minOf(1f, 900f / max(full.width, full.height))
            val scaled =
                try {
                    Bitmap.createScaledBitmap(
                        full,
                        max(1, (full.width * scale).roundToInt()),
                        max(1, (full.height * scale).roundToInt()),
                        true,
                    )
                } catch (e: Throwable) {
                    full.recycle()
                    throw e
                }
            val source =
                when {
                    decoded.embedded -> decoded.note
                    config.decodeMode == RawDecodeMode.EMBEDDED_FIRST -> "无机内照片，已使用 RAW"
                    else -> ""
                }
            if (full !== scaled) full.recycle()
            return RawPreview(scaled, info.model, style, source, decoded.libRaw)
        } finally {
            StorageHelper.cleanDir(dir)
        }
    }

    // Re-encode the JPEG so the privacy switches also apply to camera previews.
    private fun decodeRaw(
        raw: File,
        dir: File,
        config: RawTaskConfig,
        preview: Boolean = false,
        warn: (String) -> Unit,
    ): DecodedBitmap {
        if (config.decodeMode == RawDecodeMode.EMBEDDED_FIRST) {
            val file = File(dir, "embedded.jpg")
            try {
                if (
                    RawNative.isLoaded &&
                        RawNative.nativeExtractEmbeddedJpeg(raw.path, file.path, 1000) == 0 &&
                        file.length() > 10000
                ) {
                    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(file.path, options)
                    val width = options.outWidth
                    val height = options.outHeight
                    if (width >= 1000 && height > 0) {
                        options.inJustDecodeBounds = false
                        options.inSampleSize = if (preview) previewSampleSize(width, height) else 1
                        val photo = BitmapFactory.decodeFile(file.path, options)
                        if (photo != null) {
                            val rotation =
                                ExifHelper.readOrientation(file).takeIf { it > 1 }
                                    ?: ExifHelper.readOrientation(raw)
                            val oriented = applyExifOrientation(photo, rotation)
                            val size =
                                if (rotation in 5..8) "$height × $width" else "$width × $height"
                            return DecodedBitmap(
                                oriented,
                                if (preview) "机内 JPEG · $size" else "机内 JPEG",
                                true,
                            )
                        }
                    }
                }
            } finally {
                file.delete()
            }
            warn("没有可用的机内照片，已改用原色转换")
        }
        checkCancelled()
        val err = IntArray(1)
        if (RawNative.isLoaded) {
            val reference =
                if (config.autoEnhance && config.decodeMode == RawDecodeMode.AUTO_DEVELOP)
                    cameraMeter(raw, dir)
                else null
            val ev =
                if (config.decodeMode == RawDecodeMode.AUTO_DEVELOP) config.exposureTenths else 0
            fun decode(half: Boolean) =
                RawNative.nativeDecodeToBitmap(
                    raw.path,
                    config.autoEnhance,
                    half,
                    config.useCameraWb,
                    err,
                    reference,
                    ev,
                )
            decode(config.halfSize)?.let {
                return DecodedBitmap(it, "RAW", libRaw = true)
            }
            if (!config.halfSize && err[0] == -1011) {
                warn("内存不足，改用半尺寸转换")
                decode(true)?.let {
                    return DecodedBitmap(it, "RAW 半尺寸", libRaw = true)
                }
            }
        }
        checkCancelled()
        val fallback =
            runCatching { decodeStandardImage(raw, dir, false).bitmap }.getOrNull()
                ?: error("RAW 解码失败：${RawNative.errorMessage(err[0])}")
        warn("已切换系统解码器，部分调整选项可能不生效")
        if (fallback.isMutable && fallback.config == Bitmap.Config.ARGB_8888)
            return DecodedBitmap(fallback, "系统解码器")
        return try {
            DecodedBitmap(checkNotNull(fallback.copy(Bitmap.Config.ARGB_8888, true)), "系统解码器")
        } finally {
            fallback.recycle()
        }
    }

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
                if (actualFormat.supportsLossyQuality) append(" · 画质 $chosenQuality")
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

internal fun applyGrade(bitmap: Bitmap, grade: Grade, resolved: Look): Boolean {
    val cube = grade.cubeFor(resolved) ?: return false
    check(
        bitmap.isMutable &&
            RawNative.isLoaded &&
            RawNative.nativeGrade(bitmap, cube.rgb, cube.size, grade.strength)
    ) {
        "无法应用所选风格"
    }
    return true
}

// BitmapFactory.Options may leave inSampleSize at zero after the bounds-only pass.
internal fun previewSampleSize(width: Int, height: Int): Int {
    var sample = 1
    while (max(width, height) / sample > 1800) sample *= 2
    return sample
}
