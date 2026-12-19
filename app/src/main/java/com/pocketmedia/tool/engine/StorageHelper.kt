package com.pocketmedia.tool.engine

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.pocketmedia.tool.model.Formatters
import com.pocketmedia.tool.model.OutputFileRecord
import com.pocketmedia.tool.model.OutputKind
import com.pocketmedia.tool.model.SelectedFile
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

object StorageHelper {

    private const val APP_FOLDER = "PocketMedia"

    fun querySelectedFile(context: Context, uri: Uri): SelectedFile {
        var name = "file"
        var size = -1L
        val mime = context.contentResolver.getType(uri)
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                    name = cursor.getString(nameIdx)
                }
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                    size = cursor.getLong(sizeIdx)
                }
            }
        }
        if (size <= 0) {
            runCatching {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    size = pfd.statSize
                }
            }
        }
        return SelectedFile(
            uri = uri,
            displayName = sanitizeFileName(name),
            sizeBytes = size.coerceAtLeast(0L),
            mimeType = mime
        )
    }

    fun sanitizeFileName(raw: String): String {
        val cleaned = raw.replace(Regex("[\\\\/:*?\"<>|\\x00-\\x1F]"), "_").trim()
        return cleaned.ifEmpty { "output" }
    }

    fun createWorkDir(context: Context, taskId: String): File {
        val dir = File(context.cacheDir, "work_$taskId")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun cleanDir(dir: File?) {
        if (dir == null || !dir.exists()) return
        runCatching { dir.deleteRecursively() }
    }

    fun hasEnoughSpace(context: Context, requiredBytes: Long): Boolean {
        return try {
            val stat = StatFs(context.cacheDir.absolutePath)
            val available = stat.availableBytes
            available > requiredBytes
        } catch (_: Exception) {
            true
        }
    }

    fun copyUriToCache(context: Context, file: SelectedFile, workDir: File, prefix: String = "in"): File {
        val ext = Formatters.extension(file.displayName).ifEmpty {
            guessExtensionFromMime(file.mimeType)
        }
        val safeName = if (ext.isNotEmpty()) "${prefix}_${System.nanoTime()}.$ext" else "${prefix}_${System.nanoTime()}"
        val dest = File(workDir, safeName)
        val input = context.contentResolver.openInputStream(file.uri)
            ?: throw IOException("无法读取文件：${file.displayName}")
        input.use { src ->
            FileOutputStream(dest).use { out ->
                src.copyTo(out, bufferSize = 64 * 1024)
            }
        }
        return dest
    }

    fun saveToGalleryOrMusic(
        context: Context,
        sourceFile: File,
        desiredName: String,
        mimeType: String,
        kind: OutputKind,
        note: String = ""
    ): OutputFileRecord {
        val cleanName = sanitizeFileName(desiredName)
        val size = sourceFile.length()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val (collection, relativePath) = when (kind) {
                OutputKind.IMAGE -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI to
                    "${Environment.DIRECTORY_PICTURES}/$APP_FOLDER"
                OutputKind.VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI to
                    "${Environment.DIRECTORY_MOVIES}/$APP_FOLDER"
                OutputKind.AUDIO -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI to
                    "${Environment.DIRECTORY_MUSIC}/$APP_FOLDER"
            }

            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, cleanName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }

            val resolver = context.contentResolver
            val uri = resolver.insert(collection, values)
                ?: throw IOException("无法在媒体库创建输出文件：$cleanName")

            try {
                resolver.openOutputStream(uri, "w")?.use { out ->
                    FileInputStream(sourceFile).use { src ->
                        src.copyTo(out, bufferSize = 64 * 1024)
                    }
                } ?: throw IOException("无法写入输出文件：$cleanName")

                val doneValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                resolver.update(uri, doneValues, null, null)
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }

            return OutputFileRecord(
                name = cleanName,
                uri = uri,
                mimeType = mimeType,
                sizeBytes = size,
                kind = kind,
                note = note
            )
        } else {
            val baseDir = when (kind) {
                OutputKind.IMAGE -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
                OutputKind.VIDEO -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
                OutputKind.AUDIO -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
            }
            val folder = File(baseDir, APP_FOLDER).apply { mkdirs() }
            val dest = uniqueFile(folder, cleanName)
            sourceFile.copyTo(dest, overwrite = true)
            MediaScannerConnection.scanFile(
                context,
                arrayOf(dest.absolutePath),
                arrayOf(mimeType),
                null
            )
            return OutputFileRecord(
                name = dest.name,
                uri = Uri.fromFile(dest),
                mimeType = mimeType,
                sizeBytes = dest.length(),
                kind = kind,
                note = note
            )
        }
    }

    private fun uniqueFile(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val base = Formatters.baseName(name)
        val ext = Formatters.extension(name)
        var idx = 1
        while (candidate.exists()) {
            val suffix = if (ext.isNotEmpty()) ".$ext" else ""
            candidate = File(dir, "${base}_$idx$suffix")
            idx++
        }
        return candidate
    }

    fun guessExtensionFromMime(mime: String?): String {
        return when (mime?.lowercase()) {
            "image/jpeg" -> "jpg"
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/heic" -> "heic"
            "image/heif" -> "heif"
            "image/avif" -> "avif"
            "image/gif" -> "gif"
            "image/x-adobe-dng" -> "dng"
            "image/x-sony-arw" -> "arw"
            "video/mp4" -> "mp4"
            "video/quicktime" -> "mov"
            "video/x-matroska" -> "mkv"
            "video/webm" -> "webm"
            "audio/mpeg" -> "mp3"
            "audio/mp4" -> "m4a"
            "audio/wav", "audio/x-wav" -> "wav"
            "audio/flac" -> "flac"
            "audio/ogg" -> "ogg"
            else -> ""
        }
    }

    fun openFile(context: Context, record: OutputFileRecord) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(record.uri, record.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun shareFile(context: Context, record: OutputFileRecord) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = record.mimeType
            putExtra(Intent.EXTRA_STREAM, record.uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "分享 ${record.name}").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(chooser) }
    }

    fun outputFolderHint(kind: OutputKind): String {
        return when (kind) {
            OutputKind.IMAGE -> "相册 / Pictures/$APP_FOLDER"
            OutputKind.VIDEO -> "相册 / Movies/$APP_FOLDER"
            OutputKind.AUDIO -> "音乐 / Music/$APP_FOLDER"
        }
    }
}
