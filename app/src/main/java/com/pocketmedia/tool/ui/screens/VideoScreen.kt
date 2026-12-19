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
import com.pocketmedia.tool.model.Formatters
import com.pocketmedia.tool.model.VideoFpsPreset
import com.pocketmedia.tool.model.VideoMode
import com.pocketmedia.tool.model.VideoOutputFormat
import com.pocketmedia.tool.model.VideoResolutionPreset
import com.pocketmedia.tool.ui.MainViewModel
import com.pocketmedia.tool.ui.components.FilePickerCard
import com.pocketmedia.tool.ui.components.PrimaryActionButton
import com.pocketmedia.tool.ui.components.SectionCard
import com.pocketmedia.tool.ui.components.SplitControls
import com.pocketmedia.tool.ui.components.SwitchRow
import com.pocketmedia.tool.ui.components.TargetSizeSelector
import kotlin.math.max
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoScreen(vm: MainViewModel) {
    val file by vm.videoFile.collectAsState()
    val info by vm.videoInfo.collectAsState()
    val cfg by vm.videoConfig.collectAsState()

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> vm.setVideoFile(uri) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        FilePickerCard(
            title = "选择视频",
            files = listOfNotNull(file),
            buttonLabel = if (file == null) "选择视频" else "更换视频",
            hint = "支持 MP4、MOV、MKV、AVI、FLV、WebM、3GP 等；结果保存至相册 Movies/PocketMedia",
            onPick = { picker.launch(arrayOf("video/*")) },
            onClear = { vm.setVideoFile(null) }
        )

        if (info != null && info!!.durationMs > 0) {
            SectionCard(title = "原视频信息") {
                val i = info!!
                Text(
                    text = buildString {
                        append("时长：${Formatters.formatDuration(i.durationMs)}")
                        if (i.width > 0 && i.height > 0) append("  ·  ${i.width}×${i.height}")
                        if (i.bitRateBps > 0) append("  ·  ${i.bitRateBps / 1000} kbps")
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        SectionCard(title = "处理模式") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VideoMode.entries.forEach { mode ->
                    FilterChip(
                        selected = cfg.mode == mode,
                        onClick = { vm.updateVideoConfig { it.copy(mode = mode) } },
                        label = { Text(mode.label) }
                    )
                }
            }
        }

        if (cfg.mode != VideoMode.SPLIT || !cfg.losslessSplit) {
            SectionCard(title = "输出格式") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VideoOutputFormat.entries
                        .filter { cfg.mode != VideoMode.TARGET_SIZE || !it.isAudioOnly }
                        .filter { cfg.mode != VideoMode.SPLIT || !it.isAudioOnly }
                        .forEach { fmt ->
                            FilterChip(
                                selected = cfg.outputFormat == fmt,
                                onClick = { vm.updateVideoConfig { it.copy(outputFormat = fmt) } },
                                label = { Text(fmt.label) }
                            )
                        }
                }
            }
        }

        when (cfg.mode) {
            VideoMode.CONVERT -> {
                if (!cfg.outputFormat.isAudioOnly) {
                    SectionCard(title = "画质与编码参数") {
                        Text("分辨率", style = MaterialTheme.typography.bodyMedium)
                        Spacer(modifier = Modifier.height(4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            VideoResolutionPreset.entries.forEach { res ->
                                FilterChip(
                                    selected = cfg.resolution == res,
                                    onClick = { vm.updateVideoConfig { it.copy(resolution = res) } },
                                    label = { Text(res.label) }
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("帧率", style = MaterialTheme.typography.bodyMedium)
                        Spacer(modifier = Modifier.height(4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            VideoFpsPreset.entries.forEach { fps ->
                                FilterChip(
                                    selected = cfg.fps == fps,
                                    onClick = { vm.updateVideoConfig { it.copy(fps = fps) } },
                                    label = { Text(fps.label) }
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("CRF 画质因子（越小越清晰、体积越大）：${cfg.crf}", style = MaterialTheme.typography.bodyMedium)
                        Slider(
                            value = cfg.crf.toFloat(),
                            onValueChange = { v -> vm.updateVideoConfig { it.copy(crf = v.roundToInt()) } },
                            valueRange = 18f..32f
                        )
                        SwitchRow(
                            label = "优先硬件加速编码 (Media3)",
                            subtitle = "更省电更快；如遇格式不支持会自动回退 FFmpeg",
                            checked = cfg.preferHardwareEncoder,
                            onCheckedChange = { c -> vm.updateVideoConfig { it.copy(preferHardwareEncoder = c) } }
                        )
                    }
                }
            }

            VideoMode.TARGET_SIZE -> {
                SectionCard(title = "目标体积控制（≤ 目标大小）") {
                    TargetSizeSelector(
                        label = "输出上限",
                        currentBytes = cfg.targetSizeBytes,
                        presetsMb = listOf(5.0, 10.0, 20.0, 25.0, 50.0, 100.0),
                        onSelectBytes = { b -> vm.updateVideoConfig { it.copy(targetSizeBytes = b) } }
                    )

                    val durSec = (info?.durationMs ?: 0L) / 1000.0
                    if (durSec > 0.5) {
                        val estTotalKbps = ((cfg.targetSizeBytes * 8.0 * 0.91) / durSec / 1000.0).roundToInt()
                        val estVideoKbps = max(60, estTotalKbps - cfg.audioBitrateKbps)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "估算可用码率：约 $estVideoKbps kbps（画面）+ ${cfg.audioBitrateKbps} kbps（音频）" +
                                if (estVideoKbps < 800) "\n⚠️ 目标码率较低，建议允许自动降分辨率避免马赛克" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (estVideoKbps < 800) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    SwitchRow(
                        label = "码率偏低时自动降分辨率",
                        subtitle = "避免用超低码率强行压 4K/1080p 导致严重糊屏",
                        checked = cfg.autoDownscaleForTarget,
                        onCheckedChange = { c -> vm.updateVideoConfig { it.copy(autoDownscaleForTarget = c) } }
                    )
                    SwitchRow(
                        label = "先尝试硬件加速快速压制",
                        subtitle = "如果硬编体积略超目标，会自动改用 FFmpeg 2-pass 精确重压",
                        checked = cfg.preferHardwareEncoder,
                        onCheckedChange = { c -> vm.updateVideoConfig { it.copy(preferHardwareEncoder = c) } }
                    )
                }
            }

            VideoMode.SPLIT -> {
                SectionCard(title = "视频分段设置") {
                    SplitControls(
                        splitMode = cfg.splitMode,
                        totalDurationMs = info?.durationMs ?: 0L,
                        startMs = cfg.startMs,
                        endMs = cfg.endMs,
                        segmentDurationSec = cfg.segmentDurationSec,
                        segmentCount = cfg.segmentCount,
                        segmentMaxSizeBytes = cfg.segmentMaxSizeBytes,
                        losslessSplit = cfg.losslessSplit,
                        onChangeMode = { m -> vm.updateVideoConfig { it.copy(splitMode = m) } },
                        onChangeRange = { s, e -> vm.updateVideoConfig { it.copy(startMs = s, endMs = e) } },
                        onChangeDurationSec = { d -> vm.updateVideoConfig { it.copy(segmentDurationSec = d) } },
                        onChangeCount = { n -> vm.updateVideoConfig { it.copy(segmentCount = n) } },
                        onChangeMaxSizeBytes = { b -> vm.updateVideoConfig { it.copy(segmentMaxSizeBytes = b) } },
                        onChangeLossless = { l -> vm.updateVideoConfig { it.copy(losslessSplit = l) } }
                    )
                }
            }
        }

        PrimaryActionButton(
            text = if (file == null) "请先选择视频" else "开始处理视频",
            enabled = file != null,
            onClick = { vm.startVideoTask() }
        )
        Spacer(modifier = Modifier.height(16.dp))
    }
}
