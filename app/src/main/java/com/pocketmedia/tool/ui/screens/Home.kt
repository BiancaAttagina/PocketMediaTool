package com.pocketmedia.tool.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.pocketmedia.tool.R
import com.pocketmedia.tool.engine.active
import com.pocketmedia.tool.model.*
import com.pocketmedia.tool.ui.*
import com.pocketmedia.tool.ui.components.*

@Composable
fun Home(vm: MainViewModel, tasks: List<TaskRecord>, pick: () -> Unit) {
    val compact =
        androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.width <
            with(LocalDensity.current) { 370.dp.roundToPx() }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
    ) {
        Row(
            Modifier.fillMaxWidth()
                .padding(
                    top = if (compact) 12.dp else 18.dp,
                    bottom = if (compact) 14.dp else 20.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(36.dp).background(Color(0xFF0C5148), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painterResource(R.drawable.ic_launcher_foreground),
                    null,
                    Modifier.size(36.dp).graphicsLayer {
                        scaleX = 1.36f
                        scaleY = 1.36f
                    },
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(
                "口袋媒体",
                fontSize = 23.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Icon(
                Icons.Rounded.Lock,
                null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(14.dp),
            )
            Small(" 本机处理")
        }
        Box(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .clickable(enabled = !vm.loading, onClick = pick)
        ) {
            Landscape(Modifier.matchParentSize())
            Column(Modifier.padding(if (compact) 16.dp else 21.dp).widthIn(max = 200.dp)) {
                Text(
                    "开始转换",
                    fontSize = 25.sp,
                    lineHeight = 32.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
                Text(
                    "自动识别文件类型",
                    color = Color(0xFFD8F1E9),
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 4.dp, bottom = if (compact) 12.dp else 19.dp),
                )
                Row(
                    Modifier.background(Color(0xFFFFE3A8), RoundedCornerShape(30.dp))
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Rounded.Add,
                        null,
                        tint = Color(0xFF123932),
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        if (vm.loading) "读取中…" else "选择文件",
                        color = Color(0xFF123932),
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                    )
                }
            }
        }
        Heading("媒体工具", Modifier.padding(top = if (compact) 14.dp else 20.dp, bottom = 12.dp))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val single = maxWidth < 272.dp || LocalDensity.current.fontScale > 1.35f
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                tools.chunked(if (single) 1 else 2).forEach { pair ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.height(IntrinsicSize.Min),
                    ) {
                        pair.forEach { tool ->
                            Surface(
                                onClick = { vm.edit(tool) },
                                enabled = !vm.loading,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                shape = panelShape,
                                color = colors.surface,
                            ) {
                                Column(
                                    Modifier.padding(
                                        horizontal = if (compact) 12.dp else 16.dp,
                                        vertical = if (compact) 10.dp else 14.dp,
                                    )
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        ToolArt(tool, Modifier.size(if (compact) 38.dp else 44.dp))
                                        Icon(
                                            Icons.Rounded.NorthEast,
                                            null,
                                            Modifier.size(16.dp),
                                            tint = colors.outline,
                                        )
                                    }
                                    Text(
                                        if (tool == MediaTab.RAW) "RAW 显影" else tool.label,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(top = 7.dp, bottom = 2.dp),
                                    )
                                    Small(
                                        if (compact)
                                            when (tool) {
                                                MediaTab.IMAGE -> "压缩 · 切片"
                                                MediaTab.VIDEO -> "压缩 · 分段"
                                                MediaTab.AUDIO -> "转换 · 截取"
                                                else -> "原片转照片"
                                            }
                                        else
                                            when (tool) {
                                                MediaTab.IMAGE -> "转换 · 压缩 · 切片"
                                                MediaTab.VIDEO -> "压缩 · 提取音频"
                                                MediaTab.AUDIO -> "转换 · 压缩 · 截取"
                                                else -> "相机原片转照片"
                                            }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        val latest = tasks.firstOrNull { it.status == TaskStatus.RUNNING } ?: tasks.firstOrNull()
        Row(
            Modifier.padding(top = 9.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Heading(if (latest?.active == true) "处理中" else "最近任务", Modifier.weight(1f))
            if (latest != null) TextButton({ vm.navigate(Page.TASKS) }) { Text("查看全部") }
        }
        if (latest == null) {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Rounded.History,
                    null,
                    Modifier.size(20.dp),
                    tint = colors.onSurfaceVariant,
                )
                Small("转换后，可以在这里打开或分享文件。", Modifier.padding(start = 8.dp))
            }
        } else
            TaskSummary(latest) {
                vm.navigate(Page.TASKS)
                vm.selectedTask = latest.id
            }
        Spacer(Modifier.height(22.dp))
    }
}
