package com.pocketmedia.tool.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.pocketmedia.tool.engine.active
import com.pocketmedia.tool.model.*
import com.pocketmedia.tool.ui.*
import com.pocketmedia.tool.ui.components.*

@Composable
fun Home(vm: MainViewModel, tasks: List<TaskRecord>, pick: () -> Unit) {
    val compact = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 710
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
    ) {
        Spacer(Modifier.height(if (compact) 12.dp else 24.dp))
        Surface(
            onClick = pick,
            enabled = !vm.loading,
            shape = panelShape,
            color = colors.surface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                Modifier.padding(vertical = if (compact) 16.dp else 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Icon(
                    Icons.Outlined.CreateNewFolder,
                    null,
                    Modifier.size(40.dp),
                    tint = colors.primary,
                )
                Text(
                    if (vm.loading) "正在读取…" else "选择文件",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 22.sp,
                )
                Small("自动识别图片、RAW、视频和音频")
            }
        }
        Small(
            "按类型处理",
            Modifier.padding(start = 14.dp, top = if (compact) 16.dp else 26.dp, bottom = 8.dp),
        )
        Surface(shape = panelShape, color = colors.surface) {
            Column {
                tools.forEachIndexed { index, tool ->
                    if (index != 0)
                        HorizontalDivider(
                            Modifier.padding(start = 61.dp),
                            thickness = .5.dp,
                            color = colors.outlineVariant,
                        )
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable(enabled = !vm.loading) { vm.edit(tool) }
                            .heightIn(min = if (compact) 64.dp else 74.dp)
                            .padding(horizontal = 16.dp, vertical = if (compact) 8.dp else 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ToolArt(tool, Modifier.size(27.dp))
                        Column(
                            Modifier.padding(start = 18.dp, end = 8.dp).weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(tool.actionName, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                            Small(
                                when (tool) {
                                    MediaTab.IMAGE -> "格式转换、压缩、切分长图"
                                    MediaTab.RAW -> "曝光、风格、机内照片"
                                    MediaTab.VIDEO -> "压缩、分段、提取音频"
                                    else -> "格式转换、压缩、截取片段"
                                }
                            )
                        }
                        Icon(
                            Icons.Outlined.ChevronRight,
                            null,
                            Modifier.size(20.dp),
                            tint = colors.outline,
                        )
                    }
                }
            }
        }
        val latest = tasks.firstOrNull { it.active } ?: tasks.firstOrNull()
        if (latest != null) {
            Row(
                Modifier.fillMaxWidth().padding(start = 14.dp, top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Small(if (latest.active) "正在处理" else "最近记录", Modifier.weight(1f))
                TextButton({ vm.navigate(Page.TASKS) }) { Text("查看全部") }
            }
            TaskSummary(latest) {
                vm.navigate(Page.TASKS)
                vm.selectedTask = latest.id
            }
        }
        Spacer(Modifier.height(if (compact) 12.dp else 24.dp))
    }
}
