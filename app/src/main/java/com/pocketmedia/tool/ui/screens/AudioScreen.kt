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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pocketmedia.tool.model.AudioMode
import com.pocketmedia.tool.model.AudioOutputFormat
import com.pocketmedia.tool.ui.MainViewModel
import com.pocketmedia.tool.ui.components.FilePickerCard
import com.pocketmedia.tool.ui.components.PrimaryActionButton
import com.pocketmedia.tool.ui.components.SectionCard
import com.pocketmedia.tool.ui.components.SplitControls
import com.pocketmedia.tool.ui.components.TargetSizeSelector

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AudioScreen(vm: MainViewModel) {
    val files by vm.audioFiles.collectAsState()
    val infoMap by vm.audioInfoMap.collectAsState()
    val cfg by vm.audioConfig.collectAsState()

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> vm.setAudioFiles(uris) }

    val firstDurationMs = files.firstOrNull()?.let { infoMap[it.uri]?.durationMs } ?: 0L

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        FilePickerCard(
            title = "选择音频（支持批量）",
            files = files,
            buttonLabel = if (files.isEmpty()) "选择音频" else "重新选择",
            hint = "支持 MP3、M4A、AAC、WAV、FLAC、OGG、Opus、WMA、AMR 等；结果保存至 Music/PocketMedia",
            onPick = { picker.launch(arrayOf("audio/*")) },
            onClear = { vm.clearAudioFiles() }
        )

        SectionCard(title = "处理模式") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AudioMode.entries.forEach { mode ->
                    FilterChip(
                        selected = cfg.mode == mode,
                        onClick = { vm.updateAudioConfig { it.copy(mode = mode) } },
                        label = { Text(mode.label) }
                    )
                }
            }
        }

        if (cfg.mode != AudioMode.SPLIT || !cfg.losslessSplit) {
            SectionCard(title = "输出格式与参数") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AudioOutputFormat.entries.forEach { fmt ->
                        FilterChip(
                            selected = cfg.outputFormat == fmt,
                            onClick = { vm.updateAudioConfig { it.copy(outputFormat = fmt) } },
                            label = { Text(fmt.label) }
                        )
                    }
                }

                if (!cfg.outputFormat.isLossless && cfg.mode != AudioMode.TARGET_SIZE) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("目标码率", style = MaterialTheme.typography.bodyMedium)
                    Spacer(modifier = Modifier.height(4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(64, 96, 128, 192, 256, 320).forEach { kbps ->
                            FilterChip(
                                selected = cfg.bitrateKbps == kbps,
                                onClick = { vm.updateAudioConfig { it.copy(bitrateKbps = kbps) } },
                                label = { Text("$kbps kbps") }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text("采样率", style = MaterialTheme.typography.bodyMedium)
                Spacer(modifier = Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "原样", 48000 to "48 kHz", 44100 to "44.1 kHz", 16000 to "16 kHz (语音)").forEach { (sr, label) ->
                        FilterChip(
                            selected = cfg.sampleRate == sr,
                            onClick = { vm.updateAudioConfig { it.copy(sampleRate = sr) } },
                            label = { Text(label) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text("声道", style = MaterialTheme.typography.bodyMedium)
                Spacer(modifier = Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "原样", 2 to "立体声", 1 to "单声道").forEach { (ch, label) ->
                        FilterChip(
                            selected = cfg.channels == ch,
                            onClick = { vm.updateAudioConfig { it.copy(channels = ch) } },
                            label = { Text(label) }
                        )
                    }
                }
            }
        }

        when (cfg.mode) {
            AudioMode.TARGET_SIZE -> {
                SectionCard(title = "目标体积控制（≤ 目标大小）") {
                    if (cfg.outputFormat.isLossless) {
                        Text(
                            text = "注意：${cfg.outputFormat.label} 为无损格式，无法通过降码率压到指定大小，建议改选 AAC 或 Opus。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                    }
                    TargetSizeSelector(
                        label = "单个音频上限",
                        currentBytes = cfg.targetSizeBytes,
                        presetsMb = listOf(0.5, 1.0, 2.0, 5.0, 10.0),
                        onSelectBytes = { b -> vm.updateAudioConfig { it.copy(targetSizeBytes = b) } }
                    )
                }
            }
            AudioMode.SPLIT -> {
                SectionCard(title = "音频分段设置") {
                    SplitControls(
                        splitMode = cfg.splitMode,
                        totalDurationMs = firstDurationMs,
                        startMs = cfg.startMs,
                        endMs = cfg.endMs,
                        segmentDurationSec = cfg.segmentDurationSec,
                        segmentCount = cfg.segmentCount,
                        segmentMaxSizeBytes = cfg.segmentMaxSizeBytes,
                        losslessSplit = cfg.losslessSplit,
                        onChangeMode = { m -> vm.updateAudioConfig { it.copy(splitMode = m) } },
                        onChangeRange = { s, e -> vm.updateAudioConfig { it.copy(startMs = s, endMs = e) } },
                        onChangeDurationSec = { d -> vm.updateAudioConfig { it.copy(segmentDurationSec = d) } },
                        onChangeCount = { n -> vm.updateAudioConfig { it.copy(segmentCount = n) } },
                        onChangeMaxSizeBytes = { b -> vm.updateAudioConfig { it.copy(segmentMaxSizeBytes = b) } },
                        onChangeLossless = { l -> vm.updateAudioConfig { it.copy(losslessSplit = l) } }
                    )
                }
            }
            AudioMode.CONVERT -> Unit
        }

        PrimaryActionButton(
            text = if (files.isEmpty()) "请先选择音频" else "开始处理（${files.size} 个）",
            enabled = files.isNotEmpty(),
            onClick = { vm.startAudioTask() }
        )
        Spacer(modifier = Modifier.height(16.dp))
    }
}
