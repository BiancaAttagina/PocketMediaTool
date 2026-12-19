package com.pocketmedia.tool.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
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
fun TaskSummary(t: TaskRecord, expanded: Boolean? = null, action: () -> Unit) {
    Surface(
        onClick = action,
        shape =
            if (expanded == true) RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
            else panelShape,
        color = colors.surface,
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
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
                    when (expanded) {
                        true -> Icons.Rounded.ExpandLess
                        false -> Icons.Rounded.ExpandMore
                        else -> Icons.Rounded.ChevronRight
                    },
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
    val scope = rememberCoroutineScope()
    val activity = androidx.compose.ui.platform.LocalContext.current
    var clear by rememberSaveable { mutableStateOf(false) }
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
        tasks.forEach { t ->
            item(key = t.id) {
                Spacer(Modifier.height(10.dp))
                TaskSummary(t, vm.selectedTask == t.id) {
                    vm.selectedTask = if (vm.selectedTask == t.id) null else t.id
                }
            }
            if (vm.selectedTask == t.id) {
                item(key = t.id + "-info") {
                    DetailSection(last = t.outputs.isEmpty()) {
                        if (
                            t.inputSizeBytes > 0 &&
                                t.outputSizeBytes > 0 &&
                                t.status == TaskStatus.SUCCESS
                        ) {
                            val delta =
                                Formatters.formatRatioChange(t.inputSizeBytes, t.outputSizeBytes)
                            Row(
                                Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    "${Formatters.formatSize(t.inputSizeBytes)}  →  ${Formatters.formatSize(t.outputSizeBytes)}",
                                    Modifier.weight(1f),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                                Small(delta)
                            }
                        } else if (t.inputSizeBytes > 0) {
                            Small(
                                "原文件  " + Formatters.formatSize(t.inputSizeBytes),
                                Modifier.padding(vertical = 6.dp),
                            )
                        }
                        t.errorMessage?.let {
                            Text(it, Modifier.padding(vertical = 8.dp), color = colors.error)
                        }
                        if (t.errorMessage == null && t.warnings.isNotEmpty())
                            Small(t.warnings.joinToString("\n"), Modifier.padding(vertical = 8.dp))
                        t.outputs
                            .map { it.kind }
                            .distinct()
                            .forEach {
                                Small(
                                    StorageHelper.outputFolderHint(it),
                                    Modifier.padding(top = 6.dp, bottom = 6.dp),
                                )
                            }
                        if (t.active)
                            TextButton({ TaskRunnerService.cancelTask(vm.context, t.id) }) {
                                Text("取消此任务", color = colors.error)
                            }
                        else if (t.status in listOf(TaskStatus.FAILED, TaskStatus.CANCELLED)) {
                            if (TaskRunnerService.canRetry(t.id) && t.outputs.isEmpty())
                                TextButton({ vm.retry(t.id) }) { Text("重新处理") }
                            else TextButton({ vm.navigate(Page.HOME) }) { Text("重新选取文件") }
                        }
                        if (t.outputs.size in 2..100)
                            TextButton({ present(t.outputs, true) }) {
                                Text("分享全部（${t.outputs.size}）")
                            }
                    }
                }
                itemsIndexed(t.outputs, key = { i, _ -> "${t.id}-file-$i" }) { index, f ->
                    DetailSection(last = index == t.outputs.lastIndex) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (f.kind == OutputKind.IMAGE) {
                                Box(Modifier.clickable { present(listOf(f), false) }) {
                                    Preview(
                                        vm.context,
                                        SelectedFile(f.uri, f.name, f.sizeBytes, f.mimeType),
                                        MediaTab.IMAGE,
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                            }
                            Column(
                                Modifier.weight(1f)
                                    .clickable(onClickLabel = "打开 ${f.name}") {
                                        present(listOf(f), false)
                                    }
                                    .padding(vertical = 10.dp)
                            ) {
                                Text(
                                    f.name,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Small(
                                    if (t.outputs.size > 1 || t.status != TaskStatus.SUCCESS)
                                        Formatters.formatSize(f.sizeBytes)
                                    else f.note.ifBlank { Formatters.formatSize(f.sizeBytes) }
                                )
                            }

                            IconButton({ present(listOf(f), true) }) {
                                Icon(Icons.Rounded.Share, "分享 ${f.name}", tint = colors.primary)
                            }
                        }
                    }
                }
            }
        }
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
private fun DetailSection(last: Boolean, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.surface,
        shape =
            if (last) RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp)
            else androidx.compose.ui.graphics.RectangleShape,
    ) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            HorizontalDivider(thickness = .5.dp, color = colors.outlineVariant)
            Column(Modifier.padding(top = 4.dp, bottom = 10.dp), content = content)
        }
    }
}
