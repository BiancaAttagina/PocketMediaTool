package com.pocketmedia.tool.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pocketmedia.tool.engine.RawNative
import com.pocketmedia.tool.model.OutputImageFormat
import com.pocketmedia.tool.model.RawDecodeMode
import com.pocketmedia.tool.ui.MainViewModel
import com.pocketmedia.tool.ui.components.FilePickerCard
import com.pocketmedia.tool.ui.components.PrimaryActionButton
import com.pocketmedia.tool.ui.components.SectionCard
import com.pocketmedia.tool.ui.components.SwitchRow
import com.pocketmedia.tool.ui.components.TargetSizeSelector
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RawScreen(vm: MainViewModel) {
    val files by vm.rawFiles.collectAsState()
    val cfg by vm.rawConfig.collectAsState()

    // 使用 */* 以避免部分安卓相册隐藏 .ARW / .DNG 等 RAW 文件
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> vm.setRawFiles(uris) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        FilePickerCard(
            title = "选择 RAW 文件（索尼 ARW / 小米 DNG 等）",
            files = files,
            buttonLabel = if (files.isEmpty()) "选择 RAW 文件" else "重新选择",
            hint = "内置引擎：LibRaw ${RawNative.version()} + 系统 DNG 兜底。\n支持批量选择 .ARW / .DNG / .CR2 / .CR3 / .NEF / .RAF / .RW2 / .ORF 等；输出至 Pictures/PocketMedia",
            onPick = { picker.launch(arrayOf("*/*")) },
            onClear = { vm.clearRawFiles() }
        )

        SectionCard(title = "RAW 解码方式") {
            RawDecodeMode.entries.forEach { mode ->
                FilterChip(
                    selected = cfg.decodeMode == mode,
                    onClick = { vm.updateRawConfig { it.copy(decodeMode = mode) } },
                    label = { Text(mode.label) }
                )
                Text(
                    text = mode.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
                )
            }

            SwitchRow(
                label = "自动优化亮度与反差",
                subtitle = "对纯 RAW 显影施加温和黑/白点与 S 曲线，观感更接近正常直出 JPEG",
                checked = cfg.autoEnhance,
                onCheckedChange = { checked -> vm.updateRawConfig { it.copy(autoEnhance = checked) } }
            )
            SwitchRow(
                label = "优先使用相机白平衡",
                subtitle = "关闭则改用 LibRaw 自动白平衡",
                checked = cfg.useCameraWb,
                onCheckedChange = { checked -> vm.updateRawConfig { it.copy(useCameraWb = checked) } }
            )
            SwitchRow(
                label = "半尺寸极速模式",
                subtitle = "5000 万 / 6100 万像素文件推荐开启：速度快约 4 倍、内存降为 1/4",
                checked = cfg.halfSize,
                onCheckedChange = { checked -> vm.updateRawConfig { it.copy(halfSize = checked) } }
            )
        }

        SectionCard(title = "输出格式与体积控制") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutputImageFormat.entries.forEach { fmt ->
                    FilterChip(
                        selected = cfg.outputFormat == fmt,
                        onClick = { vm.updateRawConfig { it.copy(outputFormat = fmt) } },
                        label = { Text(fmt.label) }
                    )
                }
            }

            if (cfg.outputFormat.supportsLossyQuality && !cfg.enableTargetSize) {
                Spacer(modifier = Modifier.height(8.dp))
                Text("导出质量：${cfg.quality}", style = MaterialTheme.typography.bodyMedium)
                Slider(
                    value = cfg.quality.toFloat(),
                    onValueChange = { q -> vm.updateRawConfig { it.copy(quality = q.roundToInt()) } },
                    valueRange = 40f..98f
                )
            }

            SwitchRow(
                label = "限制输出小于目标大小",
                subtitle = "解出的 JPEG/WebP 自动压到目标以内",
                checked = cfg.enableTargetSize,
                onCheckedChange = { checked -> vm.updateRawConfig { it.copy(enableTargetSize = checked) } }
            )
            if (cfg.enableTargetSize) {
                Spacer(modifier = Modifier.height(6.dp))
                TargetSizeSelector(
                    label = "单张目标上限",
                    currentBytes = cfg.targetSizeBytes,
                    presetsMb = listOf(1.0, 2.0, 5.0, 8.0, 15.0),
                    onSelectBytes = { b -> vm.updateRawConfig { it.copy(targetSizeBytes = b) } }
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text("限制最长边（可选）", style = MaterialTheme.typography.bodyMedium)
            Spacer(modifier = Modifier.height(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to "原像素", 4096 to "4K", 3000 to "3000px", 2048 to "2K").forEach { (edge, label) ->
                    FilterChip(
                        selected = cfg.maxLongEdge == edge,
                        onClick = { vm.updateRawConfig { it.copy(maxLongEdge = edge) } },
                        label = { Text(label) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            SwitchRow(
                label = "保留 EXIF（拍摄参数 / 时间）",
                checked = cfg.keepExif,
                onCheckedChange = { checked -> vm.updateRawConfig { it.copy(keepExif = checked) } }
            )
            if (cfg.keepExif) {
                SwitchRow(
                    label = "保留 GPS 位置",
                    checked = cfg.keepGps,
                    onCheckedChange = { checked -> vm.updateRawConfig { it.copy(keepGps = checked) } }
                )
            }
        }

        PrimaryActionButton(
            text = if (files.isEmpty()) "请先选择 RAW 文件" else "解码并转换（${files.size} 张）",
            enabled = files.isNotEmpty(),
            onClick = { vm.startRawTask() }
        )
        Text(
            text = "提示：极少数较新的 JPEG XL 压缩 DNG 1.7（如部分旗舰手机计算摄影 RAW），LibRaw 独立版会尝试切换系统 DNG 解码器兜底。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(16.dp))
    }
}
