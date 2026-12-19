package com.pocketmedia.tool.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.util.Size
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.pocketmedia.tool.engine.StorageHelper
import com.pocketmedia.tool.engine.audioSize
import com.pocketmedia.tool.engine.imageRanges
import com.pocketmedia.tool.model.*
import com.pocketmedia.tool.ui.*
import com.pocketmedia.tool.ui.components.*
import kotlinx.coroutines.*

internal fun fileSummary(files: List<SelectedFile>, details: MediaInfo?): String =
    listOfNotNull(
            details
                ?.takeIf { files.size == 1 && it.width > 0 }
                ?.let { "${it.width} × ${it.height}" },
            details
                ?.durationMs
                ?.takeIf { files.size == 1 && it > 0 }
                ?.let(Formatters::formatDuration),
            files.sumOf { it.sizeBytes }.takeIf { it > 0 }?.let {
                if (files.firstOrNull()?.let(::detect) == MediaTab.AUDIO) audioSize(it)
                else Formatters.formatSize(it)
            },
        )
        .joinToString("   ·   ")

@Composable
fun FileHeader(vm: MainViewModel, pick: () -> Unit) {
    val d = vm.draft
    val files = d.files
    val first = files.firstOrNull() ?: return
    var manage by rememberSaveable { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp).heightIn(min = 54.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (d.tool != MediaTab.RAW) {
            Preview(first, d.tool)
            Spacer(Modifier.width(12.dp))
        }
        val batch = files.size > 1
        Column(
            Modifier.weight(1f)
                .then(
                    if (batch) Modifier.clickable { manage = true }.padding(vertical = 7.dp)
                    else Modifier
                )
        ) {
            Text(
                if (batch) "已选 ${files.size} 个文件" else first.displayName,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
            val summary = fileSummary(files, d.info)
            if (summary.isNotBlank()) Small(summary, lines = 1)
        }
        if (batch) TextButton({ manage = true }) { Text("管理") }
        TextButton(pick, enabled = !vm.loading, contentPadding = PaddingValues(4.dp)) {
            Text(if (vm.loading) "读取中" else "重选")
        }
    }
    if (manage && files.size > 1) {
        ActionSheet("已选文件", { manage = false }) {
            files.forEach { file ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(file.displayName, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Small(if (d.tool == MediaTab.AUDIO) audioSize(file.sizeBytes) else Formatters.formatSize(file.sizeBytes))
                    }
                    IconButton({
                        vm.remove(file)
                        if (files.size == 2) manage = false
                    }) {
                        Icon(Icons.Outlined.RemoveCircleOutline, "移除 ${file.displayName}")
                    }
                }
            }
        }
    }
}

@Composable
fun Editor(vm: MainViewModel, pick: () -> Unit) {
    val d = vm.draft
    if (d.tool == MediaTab.RAW) {
        RawScreen(vm, pick)
        return
    }
    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        FileHeader(vm, pick)
        if (d.files.any { it.mimeType == "image/gif" }) Small("动图只会导出第一帧。")
        if (d.operation == Operation.PHOTO_SLICE) SlicePreview(d)
        when (d.tool) {
            MediaTab.IMAGE -> ImageScreen(d)
            MediaTab.VIDEO -> VideoScreen(d)
            MediaTab.AUDIO -> AudioScreen(d)
            else -> Unit
        }
        FolderHint(d)
    }
}

@Composable
fun FolderHint(d: Draft) {
    Row(
        Modifier.padding(horizontal = 5.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Outlined.FolderOpen, null, Modifier.size(17.dp), tint = colors.onSurfaceVariant)
        Small(StorageHelper.outputFolderHint(d.destination))
    }
}

@Composable
private fun SlicePreview(d: Draft) {
    val file = d.files.firstOrNull() ?: return
    val photo = previewBitmap(file, MediaTab.IMAGE, 960) ?: return
    val width = d.info?.width ?: photo.width
    val height = d.info?.height ?: photo.height
    val ranges = runCatching { imageRanges(width, height, d.image) }.getOrNull()
    if (ranges == null) {
        Text("当前切分数量不适合这张照片", color = colors.error)
        return
    }
    Box(
        Modifier.fillMaxWidth().height(176.dp).clip(panelShape).background(colors.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.aspectRatio(width.toFloat() / height)) {
            Image(
                photo.asImageBitmap(),
                "切分预览",
                Modifier.fillMaxSize(),
                contentScale = ContentScale.FillBounds,
            )
            Canvas(Modifier.matchParentSize()) {
                ranges.drop(1).forEach {
                    val y = it.first.toFloat() * size.height / height
                    drawLine(
                        Color.Black.copy(.7f),
                        Offset(0f, y),
                        Offset(size.width, y),
                        3.dp.toPx(),
                    )
                    drawLine(Color.White, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                }
            }
        }
        Text(
            (if (d.files.size > 1) "首张 · " else "") + "${ranges.size} 张",
            Modifier.align(Alignment.BottomEnd)
                .padding(8.dp)
                .background(Color.Black.copy(.7f), RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp),
            color = Color.White,
            fontSize = 12.sp,
        )
    }
}

@Composable
internal fun previewBitmap(file: SelectedFile?, tool: MediaTab, edge: Int): Bitmap? {
    val context = LocalContext.current.applicationContext
    val image by
        produceState<Bitmap?>(null, file?.uri, edge, tool) {
            value = null
            if (file == null || tool == MediaTab.AUDIO) return@produceState
            value =
                withContext(Dispatchers.IO) {
                    val cr = context.contentResolver
                    val thumb =
                        if (Build.VERSION.SDK_INT >= 29)
                            runCatching {
                                    cr.loadThumbnail(file.uri, Size(edge, edge), null)
                                }
                                .getOrNull()
                        else null
                    thumb
                        ?: if (tool == MediaTab.IMAGE)
                            runCatching {
                                    val opts =
                                        BitmapFactory.Options().apply { inJustDecodeBounds = true }
                                    cr.openInputStream(file.uri)?.use {
                                        BitmapFactory.decodeStream(it, null, opts)
                                    }
                                    opts.inJustDecodeBounds = false
                                    opts.inSampleSize = 1
                                    while (
                                        maxOf(opts.outWidth, opts.outHeight) / opts.inSampleSize >
                                            edge * 2
                                    ) opts.inSampleSize *= 2
                                    val original =
                                        cr.openInputStream(file.uri)?.use {
                                            BitmapFactory.decodeStream(it, null, opts)
                                        }
                                    val rotation =
                                        runCatching {
                                                cr.openInputStream(file.uri)?.use {
                                                    androidx.exifinterface.media
                                                        .ExifInterface(it)
                                                        .rotationDegrees
                                                }
                                            }
                                            .getOrNull() ?: 0
                                    if (original == null || rotation == 0) original
                                    else
                                        Bitmap.createBitmap(
                                            original,
                                            0,
                                            0,
                                            original.width,
                                            original.height,
                                            android.graphics.Matrix().apply {
                                                postRotate(rotation.toFloat())
                                            },
                                            true,
                                        )
                                }
                                .getOrNull()
                        else null
                }
        }
    return image
}

@Composable
internal fun Preview(file: SelectedFile, tool: MediaTab) {
    val photo = previewBitmap(file, tool, 180)
    Box(
        Modifier.size(55.dp).clip(RoundedCornerShape(15.dp)).background(colors.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (photo == null) ToolArt(tool, Modifier.size(27.dp))
        else
            Image(
                photo.asImageBitmap(),
                null,
                Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
    }
}
