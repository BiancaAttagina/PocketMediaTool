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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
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
private fun TaskSummary(t: TaskRecord, waiting: String? = null, action: () -> Unit) {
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
                            "已导出 ${Formatters.extension(output.name).uppercase(Locale.ROOT)} · ${output.displaySize()}"
                        else waiting ?: t.stageMessage,
                        lines = 2,
                    )
                }
                if (t.status == TaskStatus.RUNNING && t.progress > 0f)
                    Text(t.percent, color = colors.primary)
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
            Small("在这里查看处理进度、打开或分享已导出的文件。")
            Button(
                { vm.navigate(Page.HOME) },
                Modifier.padding(top = 24.dp).heightIn(min = 50.dp),
            ) {
                Text("返回首页")
            }
        }
        return
    }
    val active = tasks.executionOrder()
    val completed = tasks.filterNot { it.active }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
    ) {
        if (active.isNotEmpty()) {
            item("queue") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("任务队列", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                    TextButton(vm::addAnother) { Text("返回首页，添加任务") }
                }
                Small("任务按添加顺序在后台处理，点开可查看进度或取消。")
            }
            items(active, key = { it.id }) { t ->
                Spacer(Modifier.height(10.dp))
                val waiting = if (t.status == TaskStatus.QUEUED) tasks.waitingLabel(t.id) else null
                TaskSummary(t, waiting) { vm.result(t.id) }
            }
        }
        if (completed.isNotEmpty()) {
            item("finished") {
                if (active.isNotEmpty()) Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Small("已结束 · 最近 30 条", Modifier.weight(1f))
                    TextButton({ clear = true }) { Text("清空记录") }
                }
            }
            items(completed, key = { it.id }) { t ->
                Spacer(Modifier.height(10.dp))
                TaskSummary(t) { vm.result(t.id) }
            }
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
fun ResultScreen(vm: MainViewModel, t: TaskRecord?, tasks: List<TaskRecord>) {
    val scope = rememberCoroutineScope()
    val activity = androidx.compose.ui.platform.LocalContext.current
    fun openFolder(kind: OutputKind) {
        if (!StorageHelper.openFolder(activity, kind))
            vm.say("请在文件管理器中打开 ${StorageHelper.outputDirectory(kind)}")
    }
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
            PrimaryAction("查看处理历史") { vm.navigate(Page.TASKS) }
        }
        return
    }
    val single = t.outputs.singleOrNull()
    val finished = t.status == TaskStatus.SUCCESS
    val folder = t.outputs.map { it.kind }.distinct().singleOrNull()
    fun size(bytes: Long): String =
        if (folder == OutputKind.AUDIO) audioSize(bytes) else Formatters.formatSize(bytes)
    val title =
        when (t.status) {
            TaskStatus.SUCCESS, TaskStatus.PARTIAL -> t.savedLabel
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
        if (t.active) {
            item("progress") { ProgressPanel(vm, t, tasks) }
        } else item("outcome") {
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
                t.errorMessage?.let { Text(it, color = colors.error) }
                val notes = t.warnings.joinToString("\n")
                if (notes.isNotBlank() && notes != t.errorMessage) Small(notes)
                if (t.status in listOf(TaskStatus.FAILED, TaskStatus.CANCELLED)) {
                    if (TaskRunnerService.canRetry(t.id) && t.outputs.isEmpty())
                        PrimaryAction("重新处理") { vm.retry(t.id) }
                    else PrimaryAction("返回选择文件") { vm.navigate(Page.HOME) }
                }
            }
        }
        if (!t.active && t.outputs.isNotEmpty()) {
            item {
                Panel {
                    if (t.inputSizeBytes > 0 && t.outputSizeBytes > 0 && finished) {
                        Line(
                            "文件大小",
                            detail =
                                size(t.inputSizeBytes) +
                                    "  →  " +
                                    size(t.outputSizeBytes),
                            value =
                                Formatters.formatRatioChange(t.inputSizeBytes, t.outputSizeBytes),
                        )
                    } else if (t.outputSizeBytes > 0)
                        Line("文件大小", value = size(t.outputSizeBytes))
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
                                action = { openFolder(kind) },
                            )
                        }
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (folder != null) OutlinedButton(
                            { openFolder(folder) },
                            Modifier.weight(1f).heightIn(min = 52.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                        ) {
                            Icon(Icons.Rounded.FolderOpen, null, Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("打开文件夹")
                        }
                        if (t.outputs.size <= 100) OutlinedButton(
                            { present(t.outputs, true) },
                            Modifier.weight(1f).heightIn(min = 52.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                        ) {
                            Icon(Icons.Rounded.Share, null, Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (single != null) "分享" else "分享全部")
                        }
                    }
                    PrimaryAction("继续处理", action = vm::addAnother)
                }
            }
            if (single == null) {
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
                                    Small(f.displaySize())
                                }
                            }
                            IconButton({ present(listOf(f), true) }) {
                                Icon(Icons.Rounded.Share, "分享 ${f.name}")
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun OutputFileRecord.displaySize() =
    if (kind == OutputKind.AUDIO) audioSize(sizeBytes) else Formatters.formatSize(sizeBytes)

private fun OutputFileRecord.file() = SelectedFile(uri, name, sizeBytes, mimeType)

private fun OutputFileRecord.tab() =
    when (kind) {
        OutputKind.IMAGE -> MediaTab.IMAGE
        OutputKind.VIDEO -> MediaTab.VIDEO
        OutputKind.AUDIO -> MediaTab.AUDIO
    }

@Composable
internal fun ProgressPanel(vm: MainViewModel, t: TaskRecord, tasks: List<TaskRecord>) {
    val queued = t.status == TaskStatus.QUEUED
    val stopping = t.stageMessage == "正在停止…"
    val waiting = tasks.count { it.status == TaskStatus.QUEUED }
    val status =
        when {
            queued -> "等待处理"
            stopping -> "正在停止"
            else -> "正在处理"
        }
    var confirm by rememberSaveable(t.id) { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().padding(top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                status,
                Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                fontSize = 27.sp,
                lineHeight = 35.sp,
                fontWeight = FontWeight.Bold,
            )
            if (!queued && t.progress > 0f && !stopping)
                Text(t.percent, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
        }
        Panel {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(t.title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (queued) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Rounded.Schedule, null, Modifier.size(20.dp))
                        Text(tasks.waitingLabel(t.id))
                    }
                } else {
                    if (t.progress > 0f && !stopping)
                        LinearProgressIndicator(
                            progress = { t.progress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    else LinearProgressIndicator(Modifier.fillMaxWidth())
                    Small(t.stageMessage)
                    if (t.outputs.isNotEmpty()) Small("已保存 ${t.outputs.size} 个文件")
                    if (waiting > 0) Small("还有 $waiting 个任务排队中")
                }
            }
        }
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 3.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                when {
                    stopping -> "正在取消，可以先返回首页"
                    queued -> "轮到后会自动在后台处理"
                    else -> "任务会在后台继续"
                },
                fontWeight = FontWeight.SemiBold,
                fontSize = 17.sp,
            )
            Text(
                if (stopping) "其他任务不受影响。已保存的文件可在「处理历史」中查看。"
                else "可以返回首页添加其他任务，也可以切换到其他应用。进度和结果都在首页的「处理历史」里。",
                color = colors.onSurfaceVariant,
                fontSize = 15.sp,
                lineHeight = 23.sp,
            )
        }
        PrimaryAction("返回首页，添加任务", action = vm::addAnother)
        if (!stopping)
            TextButton({ confirm = true }, Modifier.fillMaxWidth()) {
                Text(if (queued) "取消排队" else "取消处理", color = colors.error)
            }
    }
    if (confirm && !stopping)
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Heading("取消这个任务？") },
            text = { Text("只取消当前任务。原文件、已保存的文件和其他任务都会保留。") },
            confirmButton = {
                TextButton({
                    confirm = false
                    TaskRunnerService.cancelTask(vm.context, t.id)
                }) { Text("确认取消", color = colors.error) }
            },
            dismissButton = { TextButton({ confirm = false }) { Text("保留任务") } },
        )
}
