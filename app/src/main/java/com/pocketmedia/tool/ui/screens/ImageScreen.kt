package com.pocketmedia.tool.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pocketmedia.tool.model.ImageMode
import com.pocketmedia.tool.model.ImageSliceMode
import com.pocketmedia.tool.model.OutputImageFormat
import com.pocketmedia.tool.ui.MainViewModel
import com.pocketmedia.tool.ui.components.FilePickerCard
import com.pocketmedia.tool.ui.components.PrimaryActionButton
import com.pocketmedia.tool.ui.components.SectionCard
import com.pocketmedia.tool.ui.components.SwitchRow
import com.pocketmedia.tool.ui.components.TargetSizeSelector
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ImageScreen(vm: MainViewModel) {
    val files by vm.imageFiles.collectAsState()
    val cfg by vm.imageConfig.collectAsState()

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> vm.setImageFiles(uris) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        FilePickerCard(
            title = "选择图片（支持批量）",
            files = files,
            buttonLabel = if (files.isEmpty()) "选择图片" else "重新选择",
            hint = "支持 JPEG、PNG、WebP、HEIC/HEIF、AVIF、GIF、BMP 等；结果保存至相册 Pictures/PocketMedia",
            onPick = { picker.launch(arrayOf("image/*")) },
            onClear = { vm.clearImageFiles() }
        )

        SectionCard(title = "处理模式与输出格式") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ImageMode.entries.forEach { mode ->
                    FilterChip(
                        selected = cfg.mode == mode,
                        onClick = { vm.updateImageConfig { it.copy(mode = mode) } },
                        label = { Text(mode.label) }
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text("输出格式", style = MaterialTheme.typography.bodyMedium)
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutputImageFormat.entries.forEach { fmt ->
                    FilterChip(
                        selected = cfg.outputFormat == fmt,
                        onClick = { vm.updateImageConfig { it.copy(outputFormat = fmt) } },
                        label = { Text(fmt.label) }
                    )
                }
            }

            if (cfg.outputFormat.supportsLossyQuality && !cfg.enableTargetSize) {
                Spacer(modifier = Modifier.height(8.dp))
                Text("基础画质质量：${cfg.quality}", style = MaterialTheme.typography.bodyMedium)
                Slider(
                    value = cfg.quality.toFloat(),
                    onValueChange = { q -> vm.updateImageConfig { it.copy(quality = q.roundToInt()) } },
                    valueRange = 30f..98f
                )
            }
        }

        if (cfg.mode == ImageMode.SLICE_LONG) {
            SectionCard(title = "长图切片设置") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ImageSliceMode.entries.forEach { mode ->
                        FilterChip(
                            selected = cfg.sliceMode == mode,
                            onClick = { vm.updateImageConfig { it.copy(sliceMode = mode) } },
                            label = { Text(mode.label) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                when (cfg.sliceMode) {
                    ImageSliceMode.BY_ASPECT -> {
                        var wText by remember(cfg.sliceAspectWidth) { mutableStateOf(cfg.sliceAspectWidth.toString()) }
                        var hText by remember(cfg.sliceAspectHeight) { mutableStateOf(cfg.sliceAspectHeight.toString()) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = wText,
                                onValueChange = {
                                    wText = it
                                    it.toIntOrNull()?.coerceIn(1, 50)?.let { v -> vm.updateImageConfig { c -> c.copy(sliceAspectWidth = v) } }
                                },
                                label = { Text("宽比") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = hText,
                                onValueChange = {
                                    hText = it
                                    it.toIntOrNull()?.coerceIn(1, 50)?.let { v -> vm.updateImageConfig { c -> c.copy(sliceAspectHeight = v) } }
                                },
                                label = { Text("高比 (如 16)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    ImageSliceMode.BY_COUNT -> {
                        var nText by remember(cfg.sliceCount) { mutableStateOf(cfg.sliceCount.toString()) }
                        OutlinedTextField(
                            value = nText,
                            onValueChange = {
                                nText = it
                                it.toIntOrNull()?.coerceIn(2, 50)?.let { v -> vm.updateImageConfig { c -> c.copy(sliceCount = v) } }
                            },
                            label = { Text("均分张数 (2–50)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    ImageSliceMode.BY_HEIGHT -> {
                        var pxText by remember(cfg.sliceHeightPx) { mutableStateOf(cfg.sliceHeightPx.toString()) }
                        OutlinedTextField(
                            value = pxText,
                            onValueChange = {
                                pxText = it
                                it.toIntOrNull()?.coerceIn(200, 12000)?.let { v -> vm.updateImageConfig { c -> c.copy(sliceHeightPx = v) } }
                            },
                            label = { Text("单张最大高度 (px)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        SectionCard(title = "大小与元数据控制") {
            SwitchRow(
                label = "限制输出小于目标大小",
                subtitle = "自动二分搜索最高画质；仍超标则自动等比缩分辨率",
                checked = cfg.enableTargetSize,
                onCheckedChange = { checked -> vm.updateImageConfig { it.copy(enableTargetSize = checked) } }
            )
            if (cfg.enableTargetSize) {
                Spacer(modifier = Modifier.height(6.dp))
                TargetSizeSelector(
                    label = "单张目标上限",
                    currentBytes = cfg.targetSizeBytes,
                    presetsMb = listOf(0.5, 1.0, 2.0, 5.0, 10.0),
                    onSelectBytes = { b -> vm.updateImageConfig { it.copy(targetSizeBytes = b) } }
                )
            }

            if (cfg.mode == ImageMode.CONVERT_COMPRESS) {
                Spacer(modifier = Modifier.height(8.dp))
                Text("限制最长边（可选）", style = MaterialTheme.typography.bodyMedium)
                Spacer(modifier = Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "不缩放", 4096 to "4K", 2560 to "2K", 1920 to "1080p", 1280 to "720p").forEach { (edge, label) ->
                        FilterChip(
                            selected = cfg.maxLongEdge == edge,
                            onClick = { vm.updateImageConfig { it.copy(maxLongEdge = edge) } },
                            label = { Text(label) }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            SwitchRow(
                label = "保留 EXIF（拍摄时间 / 相机参数）",
                checked = cfg.keepExif,
                onCheckedChange = { checked -> vm.updateImageConfig { it.copy(keepExif = checked) } }
            )
            if (cfg.keepExif) {
                SwitchRow(
                    label = "同时保留 GPS 位置信息",
                    subtitle = "发给别人时建议关闭以保护隐私",
                    checked = cfg.keepGps,
                    onCheckedChange = { checked -> vm.updateImageConfig { it.copy(keepGps = checked) } }
                )
            }
        }

        PrimaryActionButton(
            text = if (files.isEmpty()) "请先选择图片" else "开始处理（${files.size} 张）",
            enabled = files.isNotEmpty(),
            onClick = { vm.startImageTask() }
        )
        Spacer(modifier = Modifier.height(16.dp))
    }
}
