package com.pocketmedia.tool.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pocketmedia.tool.engine.StorageHelper
import com.pocketmedia.tool.model.Formatters
import com.pocketmedia.tool.model.TaskRecord
import com.pocketmedia.tool.model.TaskStatus
import com.pocketmedia.tool.ui.MainViewModel

@Composable
fun TasksScreen(vm: MainViewModel) {
    val tasks by vm.tasks.collectAsState()
    val context = LocalContext.current

    if (tasks.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
                Text("暂无任务记录", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "去「图片 / RAW / 视频 / 音频」选择文件开始处理，\n后台切走也会继续运行并显示进度通知。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "共 ${tasks.size} 条任务",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (tasks.any { it.status != TaskStatus.RUNNING }) {
                    TextButton(onClick = { vm.clearFinishedTasks() }) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("清理已完成")
                    }
                }
            }
        }

        items(tasks, key = { it.id }) { task ->
            TaskCard(
                task = task,
                onCancel = { vm.cancelActiveTask() },
                onOpen = { StorageHelper.openFile(context, it) },
                onShare = { StorageHelper.shareFile(context, it) }
            )
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
private fun TaskCard(
    task: TaskRecord,
    onCancel: () -> Unit,
    onOpen: (com.pocketmedia.tool.model.OutputFileRecord) -> Unit,
    onShare: (com.pocketmedia.tool.model.OutputFileRecord) -> Unit
) {
    val statusColor = when (task.status) {
        TaskStatus.RUNNING -> MaterialTheme.colorScheme.primary
        TaskStatus.SUCCESS -> MaterialTheme.colorScheme.tertiary
        TaskStatus.PARTIAL -> MaterialTheme.colorScheme.secondary
        TaskStatus.FAILED -> MaterialTheme.colorScheme.error
        TaskStatus.CANCELLED -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = when (task.status) {
                        TaskStatus.RUNNING -> "处理中"
                        TaskStatus.SUCCESS -> "已完成"
                        TaskStatus.PARTIAL -> "已完成(有提示)"
                        TaskStatus.FAILED -> "失败"
                        TaskStatus.CANCELLED -> "已取消"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = statusColor
                )
            }

            Text(
                text = task.stageMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (task.status == TaskStatus.RUNNING) {
                if (task.progress > 0f) {
                    LinearProgressIndicator(
                        progress = { task.progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                OutlinedButton(onClick = onCancel) {
                    Icon(Icons.Default.Cancel, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("取消当前任务")
                }
            }

            if (task.inputSizeBytes > 0 && task.outputSizeBytes > 0) {
                val diff = Formatters.formatRatioChange(task.inputSizeBytes, task.outputSizeBytes)
                Text(
                    text = "体积变化：${Formatters.formatSize(task.inputSizeBytes)} → ${Formatters.formatSize(task.outputSizeBytes)}" +
                        if (diff.isNotEmpty()) " ($diff)" else "",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
            }

            task.errorMessage?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            if (task.warnings.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    task.warnings.take(5).forEach { w ->
                        Text(
                            text = "⚠ $w",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (task.warnings.size > 5) {
                        Text(
                            text = "… 另有 ${task.warnings.size - 5} 条提示",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (task.outputs.isNotEmpty()) {
                HorizontalDivider()
                Text(
                    text = "保存位置：${StorageHelper.outputFolderHint(task.outputs.first().kind)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                task.outputs.take(10).forEach { out ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = out.name,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildString {
                                    append(Formatters.formatSize(out.sizeBytes))
                                    if (out.note.isNotBlank()) append(" · ${out.note}")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { onOpen(out) }) {
                            Icon(Icons.Default.OpenInNew, contentDescription = "打开", modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { onShare(out) }) {
                            Icon(Icons.Default.Share, contentDescription = "分享", modifier = Modifier.size(18.dp))
                        }
                    }
                }
                if (task.outputs.size > 10) {
                    Text(
                        text = "… 还有 ${task.outputs.size - 10} 个文件已保存到对应相册/音乐文件夹",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
