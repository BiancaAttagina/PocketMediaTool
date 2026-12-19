package com.pocketmedia.tool.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pocketmedia.tool.model.Formatters
import com.pocketmedia.tool.model.SelectedFile
import com.pocketmedia.tool.model.SplitMode
import kotlin.math.roundToInt

@Composable
fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
fun FilePickerCard(
    title: String,
    files: List<SelectedFile>,
    buttonLabel: String,
    hint: String,
    onPick: () -> Unit,
    onClear: () -> Unit
) {
    SectionCard(title = title) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(onClick = onPick) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(buttonLabel)
            }
            if (files.isNotEmpty()) {
                TextButton(onClick = onClear) {
                    Icon(Icons.Default.Clear, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("清空")
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        if (files.isEmpty()) {
            Text(
                text = hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            val total = files.sumOf { it.sizeBytes }
            Text(
                text = "已选择 ${files.size} 个文件 · 共 ${Formatters.formatSize(total)}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(4.dp))
            files.take(5).forEach { f ->
                Text(
                    text = "• ${f.displayName} (${Formatters.formatSize(f.sizeBytes)})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (files.size > 5) {
                Text(
                    text = "… 以及另外 ${files.size - 5} 个文件",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun SwitchRow(
    label: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium)
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TargetSizeSelector(
    label: String,
    currentBytes: Long,
    presetsMb: List<Double>,
    onSelectBytes: (Long) -> Unit
) {
    var customText by remember(currentBytes) {
        mutableStateOf(
            if (currentBytes < 1024L * 1024L) {
                "${(currentBytes / 1024.0).roundToInt()}KB"
            } else {
                val mb = currentBytes / (1024.0 * 1024.0)
                if (mb == mb.toLong().toDouble()) "${mb.toLong()}" else String.format("%.1f", mb)
            }
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "$label（当前：≤ ${Formatters.formatSize(currentBytes)}）",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            presetsMb.forEach { mb ->
                val bytes = (mb * 1024.0 * 1024.0).toLong()
                val text = if (mb < 1.0) "${(mb * 1024).roundToInt()} KB" else "${if (mb == mb.toLong().toDouble()) mb.toLong() else mb} MB"
                FilterChip(
                    selected = kotlin.math.abs(currentBytes - bytes) < 4096L,
                    onClick = { onSelectBytes(bytes) },
                    label = { Text(text) }
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = customText,
                onValueChange = { customText = it },
                label = { Text("自定义 (如 3.5 或 800KB)") },
                singleLine = true,
                modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text)
            )
            OutlinedButton(
                onClick = {
                    parseSizeInput(customText)?.let(onSelectBytes)
                }
            ) {
                Text("应用")
            }
        }
    }
}

private fun parseSizeInput(raw: String): Long? {
    val s = raw.trim().uppercase()
    if (s.isEmpty()) return null
    return try {
        when {
            s.endsWith("KB") -> (s.removeSuffix("KB").trim().toDouble() * 1024.0).toLong().coerceAtLeast(32L * 1024L)
            s.endsWith("K") -> (s.removeSuffix("K").trim().toDouble() * 1024.0).toLong().coerceAtLeast(32L * 1024L)
            s.endsWith("GB") -> (s.removeSuffix("GB").trim().toDouble() * 1024.0 * 1024.0 * 1024.0).toLong()
            s.endsWith("MB") -> (s.removeSuffix("MB").trim().toDouble() * 1024.0 * 1024.0).toLong().coerceAtLeast(32L * 1024L)
            s.endsWith("M") -> (s.removeSuffix("M").trim().toDouble() * 1024.0 * 1024.0).toLong().coerceAtLeast(32L * 1024L)
            else -> (s.toDouble() * 1024.0 * 1024.0).toLong().coerceAtLeast(32L * 1024L)
        }
    } catch (_: NumberFormatException) {
        null
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SplitControls(
    splitMode: SplitMode,
    totalDurationMs: Long,
    startMs: Long,
    endMs: Long,
    segmentDurationSec: Int,
    segmentCount: Int,
    segmentMaxSizeBytes: Long,
    losslessSplit: Boolean,
    onChangeMode: (SplitMode) -> Unit,
    onChangeRange: (Long, Long) -> Unit,
    onChangeDurationSec: (Int) -> Unit,
    onChangeCount: (Int) -> Unit,
    onChangeMaxSizeBytes: (Long) -> Unit,
    onChangeLossless: (Boolean) -> Unit
) {
    var startText by remember(startMs) { mutableStateOf(Formatters.formatDuration(startMs)) }
    var endText by remember(endMs) { mutableStateOf(Formatters.formatDuration(endMs)) }
    var durText by remember(segmentDurationSec) { mutableStateOf(segmentDurationSec.toString()) }
    var countText by remember(segmentCount) { mutableStateOf(segmentCount.toString()) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SplitMode.entries.forEach { mode ->
                FilterChip(
                    selected = splitMode == mode,
                    onClick = { onChangeMode(mode) },
                    label = { Text(mode.label) }
                )
            }
        }

        when (splitMode) {
            SplitMode.RANGE -> {
                if (totalDurationMs > 0) {
                    Text(
                        text = "文件总时长：${Formatters.formatDuration(totalDurationMs)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = startText,
                        onValueChange = {
                            startText = it
                            Formatters.parseTimeToMs(it)?.let { ms -> onChangeRange(ms, endMs) }
                        },
                        label = { Text("开始 (如 00:10)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = endText,
                        onValueChange = {
                            endText = it
                            Formatters.parseTimeToMs(it)?.let { ms -> onChangeRange(startMs, ms) }
                        },
                        label = { Text("结束 (如 01:30)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            SplitMode.BY_DURATION -> {
                OutlinedTextField(
                    value = durText,
                    onValueChange = {
                        durText = it
                        it.toIntOrNull()?.coerceIn(1, 7200)?.let(onChangeDurationSec)
                    },
                    label = { Text("每段时长（秒）") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            SplitMode.BY_COUNT -> {
                OutlinedTextField(
                    value = countText,
                    onValueChange = {
                        countText = it
                        it.toIntOrNull()?.coerceIn(2, 50)?.let(onChangeCount)
                    },
                    label = { Text("均分份数 (2–50)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            SplitMode.BY_MAX_SIZE -> {
                TargetSizeSelector(
                    label = "每段估算大小",
                    currentBytes = segmentMaxSizeBytes,
                    presetsMb = listOf(5.0, 10.0, 20.0, 50.0, 100.0),
                    onSelectBytes = onChangeMaxSizeBytes
                )
            }
        }

        SwitchRow(
            label = "极速无损切分 (-c copy)",
            subtitle = "秒级完成但只能对齐关键帧（起止可能差 0.5–2 秒）；关闭则重编码帧级精确切分",
            checked = losslessSplit,
            onCheckedChange = onChangeLossless
        )
    }
}

@Composable
fun PrimaryActionButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
    ) {
        Icon(Icons.Default.PlayArrow, contentDescription = null)
        Spacer(modifier = Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    }
}
