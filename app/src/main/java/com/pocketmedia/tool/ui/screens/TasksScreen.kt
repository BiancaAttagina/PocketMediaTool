package com.pocketmedia.tool.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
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
import com.pocketmedia.tool.engine.*
import com.pocketmedia.tool.model.*
import com.pocketmedia.tool.ui.*
import com.pocketmedia.tool.ui.components.*
import java.text.SimpleDateFormat
import java.util.*
import kotlinx.coroutines.*

@Composable
private fun TaskSummary(t: TaskRecord, action: () -> Unit) {
    Surface(
        onClick = action,
        shape = panelShape,
        color = colors.surface,
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val icon =
                    when (t.status) {
                        TaskStatus.SUCCESS -> Icons.Rounded.Check
                        TaskStatus.FAILED -> Icons.Rounded.ErrorOutline
                        TaskStatus.QUEUED -> Icons.Rounded.Schedule
                        TaskStatus.RUNNING -> Icons.Rounded.Sync
                        TaskStatus.CANCELLED -> Icons.Rounded.Cancel
                        else -> Icons.Rounded.Info
                    }
                val preview = t.outputs.firstOrNull()?.takeIf { t.status == TaskStatus.SUCCESS }
                if (preview != null) Preview(preview.file(), preview.tab())
                else
                    Icon(
                        icon,
                        null,
                        tint =
                            when (t.status) {
                                TaskStatus.FAILED -> colors.error
                                TaskStatus.RUNNING -> colors.primary
                                else -> colors.onSurfaceVariant
                            },
                    )
                Column(Modifier.weight(1f)) {
                    Text(
                        t.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.SemiBold,
                    )
                    val output = t.outputs.singleOrNull()?.takeIf { t.status == TaskStatus.SUCCESS }
                    Small(
                        if (output != null)
                            "已导出 ${Formatters.extension(output.name).uppercase(Locale.ROOT)} · ${Formatters.formatSize(output.sizeBytes)}"
                        else t.stageMessage,
                        lines = 2,
                    )
                }
                if (t.status == TaskStatus.RUNNING)
                    Text("${(t.progress*100).toInt()}%", color = colors.primary)
                else
                    Small(
                        remember(t.createdAtMs) {
                            val today = SimpleDateFormat("yyyyMMdd", Locale.CHINA)
                            val fmt =
                                if (today.format(Date(t.createdAtMs)) == today.format(Date()))
                                    "HH:mm"
                                else "MM/dd"
                            SimpleDateFormat(fmt, Locale.CHINA).format(Date(t.createdAtMs))
                        }
                    )
                Icon(
                    Icons.Rounded.ChevronRight,
                    null,
                    Modifier.size(18.dp),
                    tint = colors.outline,
                )
            }
            if (t.status == TaskStatus.RUNNING) {
                Spacer(Modifier.height(12.dp))
                if (t.progress > 0)
                    LinearProgressIndicator(
                        progress = { t.progress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
fun TasksScreen(vm: MainViewModel, tasks: List<TaskRecord>) {
    var clear by rememberSaveable { mutableStateOf(false) }
    if (tasks.isEmpty()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(Icons.Rounded.FolderOpen, null, Modifier.size(60.dp), tint = colors.primary)
            Heading("暂无记录", Modifier.padding(vertical = 14.dp))
            Small("完成后可在这里查看结果或分享文件。")
            Button(
                { vm.navigate(Page.HOME) },
                Modifier.padding(top = 24.dp).heightIn(min = 50.dp),
            ) {
                Text("返回首页")
            }
        }
        return
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Small("最近 30 条", Modifier.weight(1f))
                TextButton({ clear = true }, enabled = tasks.any { !it.active }) { Text("清空记录") }
            }
        }
        items(tasks, key = { it.id }) { t ->
            Spacer(Modifier.height(10.dp))
            TaskSummary(t) { vm.result(t.id) }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
    if (clear)
        AlertDialog(
            onDismissRequest = { clear = false },
            title = { Heading("清空已结束的任务？") },
            text = { Text("已保存的文件和进行中的任务都会保留。") },
            confirmButton = {
                TextButton({
                    TaskRunnerService.clearFinished(vm.context)
                    clear = false
                    vm.selectedTask = null
                }) {
                    Text("清空记录")
                }
            },
            dismissButton = { TextButton({ clear = false }) { Text("取消") } },
        )
}

@Composable
fun ResultScreen(vm: MainViewModel, t: TaskRecord?) {
    val scope = rememberCoroutineScope()
    val activity = androidx.compose.ui.platform.LocalContext.current
    fun present(files: List<OutputFileRecord>, share: Boolean) {
        scope.launch {
            val ok =
                withContext(Dispatchers.IO) {
                    files.all { f ->
                        runCatching {
                                vm.context.contentResolver
                                    .openAssetFileDescriptor(f.uri, "r")
                                    ?.use { true } ?: false
                            }
                            .getOrDefault(false)
                    }
                }
            if (!ok) vm.say("文件已被移动或删除，请检查保存目录")
            else if (!StorageHelper.present(activity, files, share)) vm.say("找不到支持该格式的应用")
        }
    }

    if (t == null) {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
            Heading("未找到这条记录")
            Spacer(Modifier.height(24.dp))
            PrimaryAction("查看处理记录") { vm.navigate(Page.TASKS) }
        }
        return
    }
    val single = t.outputs.singleOrNull()
    val finished = t.status == TaskStatus.SUCCESS
    val title =
        when (t.status) {
            TaskStatus.SUCCESS -> "已保存" + if (t.outputs.size > 1) " ${t.outputs.size} 个文件" else ""
            TaskStatus.PARTIAL -> "部分文件已保存"
            TaskStatus.FAILED -> "导出失败"
            TaskStatus.CANCELLED -> "已取消"
            TaskStatus.QUEUED -> "等待处理"
            TaskStatus.RUNNING -> "正在处理"
        }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(
                Modifier.fillMaxWidth().padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (single != null && single.kind != OutputKind.AUDIO) {
                    val photo = previewBitmap(single.file(), single.tab(), 1000)
                    if (photo != null)
                        Image(
                            photo.asImageBitmap(),
                            "打开导出结果",
                            Modifier.fillMaxWidth()
                                .heightIn(max = 258.dp)
                                .clip(panelShape)
                                .background(colors.surfaceVariant)
                                .clickable { present(listOf(single), false) },
                            contentScale = ContentScale.Fit,
                        )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    title,
                    fontSize = 27.sp,
                    lineHeight = 35.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (t.status == TaskStatus.FAILED) colors.error else colors.onSurface,
                )
                Text(
                    single?.name ?: t.title,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (t.active) {
                    Small(t.stageMessage)
                    if (t.progress > 0) {
                        LinearProgressIndicator(
                            progress = { t.progress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Small("${(t.progress*100).toInt()}%")
                    } else LinearProgressIndicator(Modifier.fillMaxWidth())
                    TextButton({ TaskRunnerService.cancelTask(vm.context, t.id) }) {
                        Text("取消处理", color = colors.error)
                    }
                }
                t.errorMessage?.let { Text(it, color = colors.error) }
                if (t.warnings.isNotEmpty()) Small(t.warnings.joinToString("\n"))
                if (t.status in listOf(TaskStatus.FAILED, TaskStatus.CANCELLED)) {
                    if (TaskRunnerService.canRetry(t.id) && t.outputs.isEmpty())
                        PrimaryAction("重新处理") { vm.retry(t.id) }
                    else PrimaryAction("返回选择文件") { vm.navigate(Page.HOME) }
                }
            }
        }
        if (t.outputs.isNotEmpty()) {
            item {
                Panel {
                    if (t.inputSizeBytes > 0 && t.outputSizeBytes > 0 && finished) {
                        Line(
                            "文件大小",
                            detail =
                                Formatters.formatSize(t.inputSizeBytes) +
                                    "  →  " +
                                    Formatters.formatSize(t.outputSizeBytes),
                            value =
                                Formatters.formatRatioChange(t.inputSizeBytes, t.outputSizeBytes),
                        )
                    } else if (t.outputSizeBytes > 0)
                        Line("文件大小", value = Formatters.formatSize(t.outputSizeBytes))
                    if (single != null && single.note.isNotBlank())
                        Small(single.note, Modifier.padding(vertical = 6.dp))
                    t.outputs
                        .map { it.kind }
                        .distinct()
                        .forEach { kind ->
                            Line(
                                "保存位置",
                                detail = StorageHelper.outputFolderHint(kind),
                                icon = Icons.Rounded.FolderOpen,
                            )
                        }
                }
            }
            if (single != null)
                item {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            { present(listOf(single), false) },
                            Modifier.weight(1f).heightIn(min = 54.dp),
                        ) {
                            Text("打开文件")
                        }
                        PrimaryAction("分享", Modifier.weight(1f)) { present(listOf(single), true) }
                    }
                }
            else {
                if (t.outputs.size <= 100)
                    item { PrimaryAction("分享全部（${t.outputs.size}）") { present(t.outputs, true) } }
                itemsIndexed(t.outputs, key = { i, _ -> "file-$i" }) { _, f ->
                    Panel {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                Modifier.weight(1f)
                                    .clickable { present(listOf(f), false) }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Preview(f.file(), f.tab())
                                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                    Text(
                                        f.name,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Small(Formatters.formatSize(f.sizeBytes))
                                }
                            }
                            IconButton({ present(listOf(f), true) }) {
                                Icon(Icons.Rounded.Share, "分享 ${f.name}")
                            }
                        }
                    }
                }
            }
            item {
                TextButton({ vm.navigate(Page.HOME) }, Modifier.fillMaxWidth()) { Text("继续处理") }
            }
        }
    }
}

private fun OutputFileRecord.file() = SelectedFile(uri, name, sizeBytes, mimeType)

private fun OutputFileRecord.tab() =
    when (kind) {
        OutputKind.IMAGE -> MediaTab.IMAGE
        OutputKind.VIDEO -> MediaTab.VIDEO
        OutputKind.AUDIO -> MediaTab.AUDIO
    }
