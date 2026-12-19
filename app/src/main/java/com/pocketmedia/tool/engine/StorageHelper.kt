package com.pocketmedia.tool.engine

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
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
        context.contentResolver
            .query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )
            ?.use { cursor ->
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
            mimeType = mime,
        )
    }

    fun sanitizeFileName(raw: String): String {
        val cleaned = raw.replace(Regex("[\\\\/:*?\"<>|\\x00-\\x1F]"), "_").trim()
        return cleaned
            .trim('.')
            .ifEmpty { "output" }
            .let { if (it.length > 74) it.take(44) + "_" + it.takeLast(28) else it }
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

    fun copyUriToCache(
        context: Context,
        file: SelectedFile,
        workDir: File,
        prefix: String = "in",
    ): File {
        val ext =
            Formatters.extension(file.displayName).takeIf { it.matches(Regex("[a-z0-9]{1,10}")) }
                ?: run { guessExtensionFromMime(file.mimeType) }
        val safeName =
            if (ext.isNotEmpty()) "${prefix}_${System.nanoTime()}.$ext"
            else "${prefix}_${System.nanoTime()}"
        val dest = File(workDir, safeName)
        val input =
            context.contentResolver.openInputStream(file.uri)
                ?: throw IOException("无法读取文件：${file.displayName}")
        input.use { src ->
            FileOutputStream(dest).use { out -> src.copyTo(out, bufferSize = 64 * 1024) }
        }
        return dest
    }

    fun saveToGalleryOrMusic(
        context: Context,
        sourceFile: File,
        desiredName: String,
        mimeType: String,
        kind: OutputKind,
        note: String = "",
    ): OutputFileRecord {
        val cleanName = sanitizeFileName(desiredName)
        val size = sourceFile.length()
        if (size == 0L) throw IOException("输出为空，请换一种格式重试")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val relativePath = outputDirectory(kind)
            val collection = when (kind) {
                OutputKind.IMAGE -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                OutputKind.VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                OutputKind.AUDIO -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            }

            val values =
                ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, cleanName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }

            val resolver = context.contentResolver
            val uri =
                resolver.insert(collection, values) ?: throw IOException("无法在媒体库创建输出文件：$cleanName")

            try {
                resolver.openOutputStream(uri, "w")?.use { out ->
                    FileInputStream(sourceFile).use { src ->
                        src.copyTo(out, bufferSize = 64 * 1024)
                    }
                } ?: throw IOException("无法写入输出文件：$cleanName")

                val doneValues =
                    ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                if (resolver.update(uri, doneValues, null, null) != 1) throw IOException("媒体库保存失败")
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }

            return OutputFileRecord(
                name =
                    runCatching { querySelectedFile(context, uri).displayName }
                        .getOrDefault(cleanName),
                uri = uri,
                mimeType = mimeType,
                sizeBytes = size,
                kind = kind,
                note = note,
            )
        } else {
            val baseDir =
                when (kind) {
                    OutputKind.IMAGE ->
                        Environment.getExternalStoragePublicDirectory(
                            Environment.DIRECTORY_PICTURES
                        )
                    OutputKind.VIDEO ->
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
                    OutputKind.AUDIO ->
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
                }
            val folder = File(baseDir, APP_FOLDER).apply { mkdirs() }
            val dest = uniqueFile(folder, cleanName)
            if (!dest.createNewFile()) throw IOException("文件名已被占用，请重试")
            try {
                sourceFile.inputStream().use { input ->
                    dest.outputStream().use { input.copyTo(it) }
                }
            } catch (e: IOException) {
                dest.delete()
                throw e
            }
            MediaScannerConnection.scanFile(
                context,
                arrayOf(dest.absolutePath),
                arrayOf(mimeType),
                null,
            )
            return OutputFileRecord(
                name = dest.name,
                uri =
                    FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        dest,
                    ),
                mimeType = mimeType,
                sizeBytes = dest.length(),
                kind = kind,
                note = note,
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
            "audio/wav",
            "audio/x-wav" -> "wav"
            "audio/flac" -> "flac"
            "audio/ogg" -> "ogg"
            else -> ""
        }
    }

    fun present(context: Context, records: List<OutputFileRecord>, share: Boolean): Boolean =
        runCatching {
                val first = records.first()
                val intent =
                    Intent().apply {
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        if (!share) {
                            action = Intent.ACTION_VIEW
                            setDataAndType(first.uri, first.mimeType)
                        } else {
                            type = records.map { it.mimeType }.distinct().singleOrNull() ?: "*/*"
                            clipData =
                                ClipData.newRawUri("PocketMedia", first.uri).apply {
                                    records.drop(1).forEach { addItem(ClipData.Item(it.uri)) }
                                }
                            if (records.size == 1) {
                                action = Intent.ACTION_SEND
                                putExtra(Intent.EXTRA_STREAM, first.uri)
                            } else {
                                action = Intent.ACTION_SEND_MULTIPLE
                                putParcelableArrayListExtra(
                                    Intent.EXTRA_STREAM,
                                    ArrayList(records.map { it.uri }),
                                )
                            }
                        }
                    }
                context.startActivity(if (share) Intent.createChooser(intent, "分享文件") else intent)
            }
            .isSuccess

    fun outputDirectory(kind: OutputKind): String =
        when (kind) {
            OutputKind.IMAGE -> Environment.DIRECTORY_PICTURES
            OutputKind.VIDEO -> Environment.DIRECTORY_MOVIES
            OutputKind.AUDIO -> Environment.DIRECTORY_MUSIC
        } + "/$APP_FOLDER"

    internal fun folderIntent(kind: OutputKind): Intent {
        val directory = DocumentsContract.buildDocumentUri(
            "com.android.externalstorage.documents", "primary:${outputDirectory(kind)}"
        )
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(directory, DocumentsContract.Document.MIME_TYPE_DIR)
    }

    fun openFolder(context: Context, kind: OutputKind): Boolean {
        val intent = folderIntent(kind)
        // Address a directory browser explicitly. Some ROMs also register generic file viewers.
        val handlers = context.packageManager.queryIntentActivities(
            intent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY,
        ).map { it.activityInfo }.filter { it.exported }
        val browser = handlers.firstOrNull {
            it.packageName == "com.android.documentsui" || it.packageName == "com.google.android.documentsui"
        } ?: handlers.firstOrNull {
            it.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0
        } ?: handlers.singleOrNull()
        if (browser != null && runCatching {
                context.startActivity(intent.setClassName(browser.packageName, browser.name))
            }.isSuccess) return true

        // On devices without a directory viewer, show the same location in the system Files UI.
        // No tree grant, no request for broad storage access, no media file handed to a player.
        return runCatching {
            context.startActivity(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                type = "*/*"
                addCategory(Intent.CATEGORY_OPENABLE)
                putExtra(DocumentsContract.EXTRA_INITIAL_URI, intent.data)
            })
        }.isSuccess
    }

    fun outputFolderHint(kind: OutputKind): String = outputDirectory(kind)
}
