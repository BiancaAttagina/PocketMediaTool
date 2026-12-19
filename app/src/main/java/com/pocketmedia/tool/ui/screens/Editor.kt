package com.pocketmedia.tool.ui.screens

import android.content.Context
import android.os.Build
import android.util.Size
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.pocketmedia.tool.engine.StorageHelper
import com.pocketmedia.tool.model.*
import com.pocketmedia.tool.ui.*
import com.pocketmedia.tool.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun Editor(vm: MainViewModel, pick: () -> Unit) {
    val d = vm.draft
    val files = d.files
    val first = files.firstOrNull()
    val details = d.info
    var expand by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (first == null) {
            Surface(
                onClick = pick,
                enabled = !vm.loading,
                shape = panelShape,
                color = colors.primaryContainer,
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ToolArt(d.tool, Modifier.size(52.dp))
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Heading(if (vm.loading) "读取中…" else "选择${d.tool.label}")
                        Small(
                            when (d.tool) {
                                MediaTab.VIDEO -> "每次处理一个视频"
                                MediaTab.RAW -> "支持 ARW、DNG 等原片"
                                MediaTab.IMAGE -> "支持多选，动图只导出首帧"
                                else -> "可批量选择多个音频文件"
                            }
                        )
                    }
                    Icon(Icons.Rounded.AddCircle, null, tint = colors.primary)
                }
            }
        } else if (d.tool == MediaTab.RAW && files.size == 1) {
            Row(
                Modifier.fillMaxWidth().padding(start = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    first.displayName,
                    Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.Medium,
                )
                Small(Formatters.formatSize(first.sizeBytes))
                TextButton(pick, enabled = !vm.loading) { Text(if (vm.loading) "读取中" else "重选") }
            }
        } else
            Panel {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Preview(vm.context, first, d.tool)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(
                            if (files.size == 1) first.displayName else "已选 ${files.size} 个文件",
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Small(
                            listOfNotNull(
                                    files
                                        .sumOf { it.sizeBytes }
                                        .takeIf { it > 0 }
                                        ?.let(Formatters::formatSize),
                                    details
                                        ?.takeIf { it.width > 0 && files.size == 1 }
                                        ?.let { "${it.width}×${it.height}" },
                                    details
                                        ?.durationMs
                                        ?.takeIf { it > 0 && files.size == 1 }
                                        ?.let(Formatters::formatDuration),
                                )
                                .joinToString(" · ")
                        )
                    }
                    TextButton(pick, enabled = !vm.loading) {
                        Text(if (vm.loading) "读取中" else "重选")
                    }
                }
                if (files.size > 1) {
                    HorizontalDivider(color = colors.outlineVariant)
                    Line(if (expand) "收起列表" else "管理已选文件", action = { expand = !expand }) {
                        Icon(
                            if (expand) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            null,
                        )
                    }
                    if (expand)
                        files.forEach { file ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Small(file.displayName, Modifier.weight(1f), 2)
                                IconButton({
                                    d.files = files - file
                                    d.info = null
                                }) {
                                    Icon(
                                        Icons.Rounded.RemoveCircleOutline,
                                        "移除 ${file.displayName}",
                                    )
                                }
                            }
                        }
                }
                if (files.any { it.mimeType == "image/gif" }) Small("动图只会导出第一帧。")
            }
        when (d.tool) {
            MediaTab.IMAGE -> ImageScreen(d)
            MediaTab.RAW -> RawScreen(d)
            MediaTab.VIDEO -> VideoScreen(d)
            MediaTab.AUDIO -> AudioScreen(d)
            else -> Unit
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 6.dp),
        ) {
            Icon(
                Icons.Rounded.FolderOpen,
                null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(19.dp),
            )
            Small("  ${StorageHelper.outputFolderHint(d.destination)}")
        }
        Small("另存为新文件，原件保持不变。", Modifier.padding(start = 6.dp, bottom = 16.dp))
    }
}

@Composable
internal fun Preview(context: Context, file: SelectedFile, tool: MediaTab) {
    val bitmap by
        produceState<android.graphics.Bitmap?>(null, file.uri) {
            value = null
            if (tool == MediaTab.AUDIO || tool == MediaTab.RAW) return@produceState
            value =
                withContext(Dispatchers.IO) {
                    runCatching {
                            if (Build.VERSION.SDK_INT >= 29)
                                context.contentResolver.loadThumbnail(
                                    file.uri,
                                    Size(160, 160),
                                    null,
                                )
                            else null
                        }
                        .getOrNull()
                }
        }
    val image = bitmap
    if (image == null) ToolArt(tool, Modifier.size(50.dp))
    else
        Image(
            image.asImageBitmap(),
            null,
            Modifier.size(54.dp).clip(RoundedCornerShape(14.dp)),
            contentScale = ContentScale.Crop,
        )
}
