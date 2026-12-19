package com.pocketmedia.tool.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.pocketmedia.tool.R
import com.pocketmedia.tool.engine.active
import com.pocketmedia.tool.model.*
import com.pocketmedia.tool.ui.*
import com.pocketmedia.tool.ui.components.*

@Composable
fun MediaDock(vm: MainViewModel) {
    Box(
        Modifier.widthIn(max = 500.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints(
            Modifier.fillMaxWidth()
                .clip(CircleShape)
                .background(colors.surfaceVariant)
                .padding(5.dp)
        ) {
            val mark by
                animateFloatAsState(
                    homeTabs.indexOf(vm.category.homeTab).toFloat(),
                    animationSpec = tween(200),
                    label = "当前文件类型",
                )
            val ink = colors.onSurface
            val track = maxWidth / homeTabs.size
            Box(
                Modifier.matchParentSize()
                    .offset { IntOffset((track * mark).roundToPx(), 0) }
                    .wrapContentWidth(Alignment.Start)
                    .width(track)
                    .background(ink, CircleShape)
            )
            Row(Modifier.fillMaxWidth().selectableGroup()) {
                homeTabs.forEachIndexed { i, type ->
                    val active = vm.category.homeTab == type
                    val fg =
                        if (kotlin.math.abs(mark - i) < .5f) colors.surface
                        else colors.onSurfaceVariant
                    Column(
                        Modifier.weight(1f)
                            .clip(CircleShape)
                            .selectable(active, enabled = !vm.loading, role = Role.Tab) {
                                vm.choose(type)
                            }
                            .heightIn(min = 58.dp)
                            .padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            when (type) {
                                MediaTab.IMAGE -> Icons.Outlined.PhotoLibrary
                                MediaTab.VIDEO -> Icons.Outlined.Movie
                                else -> Icons.Outlined.GraphicEq
                            },
                            null,
                            tint = fg,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            type.title,
                            color = fg,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun Home(vm: MainViewModel, tasks: List<TaskRecord>, pick: (Operation?) -> Unit) {
    val type = vm.category
    val selection = vm.input
    val items = operations(type)
    val photos = type == MediaTab.IMAGE
    val raw = type == MediaTab.RAW
    val rows = items.size + if (photos) 1 else 0
    val active = tasks.executionOrder()
    val recent = tasks.find { it.id == vm.backgroundTask && !it.active }
    val status = active.firstOrNull() ?: recent
    LaunchedEffect(status?.id, status?.active) {
        if (status != null && !status.active) {
            kotlinx.coroutines.delay(9000)
            vm.dismissCompletion(status.id)
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(colors.surface)) {
        val height = maxHeight
        val wide = maxWidth > 660.dp && maxWidth > maxHeight
        val compact = height < 610.dp
        val row =
            when {
                compact && rows >= 5 -> 60.dp
                compact -> 65.dp
                else -> 79.dp
            }
        // Leave room for larger text before letting the cover use the remaining height.
        val lines = if (raw && maxWidth < 360.dp) 65.sp else 45.sp
        val textHeight = with(LocalDensity.current) { lines.toDp() } + 16.dp
        val menuHeight = maxOf(row, textHeight) * rows
        val space = (if (status != null) 64.dp else 0.dp) + (if (raw) 48.dp else 0.dp)
        val heroH by
            animateDpAsState(
                (height - menuHeight - space - 18.dp).coerceIn(
                    if (compact) 184.dp else 220.dp,
                    if (type == MediaTab.RAW) 436.dp else 366.dp,
                ),
                animationSpec = tween(200),
                label = "媒体预览区域",
            )
        @Composable
        fun menu() {
            Column(
                Modifier.fillMaxWidth()
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
                    )
                    .padding(horizontal = 22.dp)
            ) {
                if (status != null) {
                    TaskStrip(status, active.size) {
                        if (active.size > 1) vm.navigate(Page.TASKS)
                        else vm.result(status.id, history = false)
                    }
                }
                if (raw) {
                    TextButton(
                        onClick = { vm.choose(MediaTab.IMAGE) },
                        enabled = !vm.loading,
                        contentPadding = PaddingValues(horizontal = 0.dp),
                    ) {
                        Icon(Icons.Rounded.ChevronLeft, null, Modifier.size(22.dp))
                        Text("返回照片", fontSize = 15.sp)
                    }
                }
                items.forEachIndexed { index, op ->
                    if (index != 0)
                        HorizontalDivider(
                            Modifier.padding(start = 55.dp),
                            thickness = .5.dp,
                            color = colors.outlineVariant.copy(alpha = .72f),
                        )
                    ActionRow(op, row, !vm.loading) {
                        if (selection == null) pick(op) else vm.edit(op)
                    }
                }
                if (photos) {
                    HorizontalDivider(thickness = .7.dp, color = colors.outlineVariant)
                    MenuRow(
                        title = "RAW 原片",
                        hint = "RAW 转换、提取机内照片",
                        icon = Icons.Outlined.Camera,
                        height = row,
                        enabled = !vm.loading,
                    ) { vm.choose(MediaTab.RAW) }
                }
            }
        }
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                Cover(vm, Modifier.weight(.47f).fillMaxHeight(), tasks, pick)
                Column(
                    Modifier.weight(.53f)
                        .fillMaxHeight()
                        .background(colors.surface)
                        .statusBarsPadding()
                        .verticalScroll(key(type) { rememberScrollState() }),
                    verticalArrangement = Arrangement.Center,
                ) {
                    menu()
                }
            }
        } else {
            val scroll = key(type) { rememberScrollState() }
            Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                Box {
                    Cover(vm, Modifier.fillMaxWidth().height(heroH), tasks, pick, rounded = true)
                    Box(
                        Modifier.fillMaxWidth()
                            .height(22.dp)
                            .align(Alignment.BottomCenter)
                            .background(
                                colors.surface,
                                RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                            )
                    )
                }
                Column(
                    Modifier.widthIn(max = 640.dp)
                        .fillMaxWidth()
                        .align(Alignment.CenterHorizontally)
                        .heightIn(min = (height - heroH).coerceAtLeast(0.dp))
                        .padding(vertical = 6.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    menu()
                }
            }
        }
    }
}

@Composable
private fun Cover(
    vm: MainViewModel,
    modifier: Modifier,
    tasks: List<TaskRecord>,
    pick: (Operation?) -> Unit,
    rounded: Boolean = false,
) {
    val input = vm.input
    val type = vm.category
    val file = input?.files?.firstOrNull()
    val busy = vm.loading
    val n = input?.files?.size ?: 0
    val label =
        when {
            busy -> "正在读取…"
            n > 1 -> "已选 $n 个文件"
            file != null -> file.displayName
            else -> if (type == MediaTab.RAW) "选择 RAW 原片" else "选择${type.title}"
        }
    val photo = previewBitmap(file, type, 1100)
    Box(modifier.background(Color(0xff121214))) {
        if (file == null) {
            Crossfade(type, animationSpec = tween(210), label = "封面") { current ->
                Image(
                    painterResource(
                        when (current) {
                            MediaTab.IMAGE -> R.drawable.cover_photo
                            MediaTab.RAW -> R.drawable.cover_raw
                            MediaTab.VIDEO -> R.drawable.cover_video
                            else -> R.drawable.cover_audio
                        }
                    ),
                    null,
                    Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    alignment = BiasAlignment(.34f, 0f),
                )
            }
        } else if (photo != null) {
            Image(
                photo.asImageBitmap(),
                "已选文件预览",
                Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Icon(
                if (type == MediaTab.AUDIO) Icons.Outlined.GraphicEq
                else if (type == MediaTab.VIDEO) Icons.Outlined.Movie else Icons.Outlined.CameraAlt,
                null,
                Modifier.size(86.dp).align(Alignment.Center),
                tint = Color.White.copy(.38f),
            )
        }
        Box(
            Modifier.matchParentSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(.46f),
                        .35f to if (file == null) Color.Transparent else Color.Black.copy(.12f),
                        .58f to if (file == null) Color.Transparent else Color.Black.copy(.5f),
                        1f to Color.Black.copy(.82f),
                    )
                )
        )
        if (file == null)
            Box(
                Modifier.matchParentSize()
                    .clickable(interactionSource = null, indication = null, enabled = !busy) {
                        pick(null)
                    }
                    .clearAndSetSemantics {}
            )
        Column(
            Modifier.fillMaxSize()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                    )
                )
                .padding(
                    start = 20.dp,
                    end = 20.dp,
                    top = 8.dp,
                    bottom = if (rounded) 36.dp else 20.dp,
                ),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                HistoryButton(tasks.count { it.active }, Modifier.weight(1f, fill = false)) {
                    vm.navigate(Page.TASKS)
                }
                Spacer(Modifier.width(8.dp))
                FrostButton({ vm.navigate(Page.SETTINGS) }, true) {
                    Icon(Icons.Outlined.Settings, "设置", Modifier.size(21.dp))
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (file == null) {
                    Surface(
                        onClick = { pick(null) },
                        enabled = !busy,
                        shape = CircleShape,
                        color = Color.White,
                        contentColor = Color(0xff121316),
                        modifier = Modifier.heightIn(min = 52.dp),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (!busy) Icon(Icons.Rounded.Add, null, Modifier.size(23.dp))
                            else CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text(
                                label,
                                fontSize = 16.sp,
                                lineHeight = 22.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                } else {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            label,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            fileSummary(input.files, input.info),
                            fontSize = 13.sp,
                            color = Color.White.copy(.87f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    FrostButton({ if (!busy) pick(null) }) { Text("重选", fontSize = 14.sp) }
                    Spacer(Modifier.width(8.dp))
                    FrostButton({ if (!busy) vm.clearFiles() }, true) {
                        Icon(Icons.Rounded.Close, "移除所选文件", Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun FrostButton(
    click: () -> Unit,
    circle: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    Surface(
        onClick = click,
        shape = CircleShape,
        color = Color(0x70323235),
        contentColor = Color.White,
        border = BorderStroke(.7.dp, Color.White.copy(.32f)),
    ) {
        Row(
            if (circle) Modifier.size(46.dp)
            else Modifier.heightIn(min = 46.dp).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            content = content,
        )
    }
}

@Composable
fun ActionRow(op: Operation, height: Dp, enabled: Boolean = true, action: () -> Unit) {
    val icon =
        when (op) {
            Operation.PHOTO_FORMAT,
            Operation.VIDEO_FORMAT,
            Operation.AUDIO_FORMAT -> Icons.Outlined.SwapHoriz
            Operation.PHOTO_COMPRESS,
            Operation.AUDIO_COMPRESS,
            Operation.VIDEO_COMPRESS -> Icons.Outlined.Compress
            Operation.PHOTO_RESIZE -> Icons.Outlined.AspectRatio
            Operation.PHOTO_SLICE -> Icons.Outlined.GridView
            Operation.RAW_DEVELOP -> Icons.Outlined.Tune
            Operation.RAW_EMBEDDED -> Icons.Outlined.PhotoCamera
            Operation.VIDEO_EXTRACT -> Icons.Outlined.GraphicEq
            Operation.AUDIO_TRIM,
            Operation.VIDEO_TRIM -> Icons.Outlined.ContentCut
            Operation.AUDIO_SPLIT,
            Operation.VIDEO_SPLIT -> Icons.Outlined.ViewWeek
        }
    MenuRow(op.title, op.hint, icon, height, enabled, action)
}

@Composable
private fun MenuRow(
    title: String,
    hint: String,
    icon: ImageVector,
    height: Dp,
    enabled: Boolean,
    action: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = action)
            .heightIn(min = height)
            .padding(vertical = if (height <= 62.dp) 6.dp else 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(29.dp))
        Spacer(Modifier.width(23.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 23.sp)
            Small(hint)
        }
        Icon(Icons.Rounded.ChevronRight, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
    }
}

@Composable
private fun HistoryButton(count: Int, modifier: Modifier, open: () -> Unit) {
    val ink = Color(0xff141416)
    Surface(
        onClick = open,
        modifier = modifier,
        shape = CircleShape,
        color = Color.White,
        contentColor = ink,
        shadowElevation = 3.dp,
    ) {
        Row(
            Modifier.heightIn(min = 48.dp).padding(horizontal = 15.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Icon(Icons.Rounded.History, null, Modifier.size(23.dp))
            Text(
                "处理历史",
                Modifier.weight(1f, fill = false),
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                lineHeight = 21.sp,
            )
            if (count > 0) {
                Text(
                    count.toString(),
                    Modifier.background(ink, CircleShape)
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                        .clearAndSetSemantics { contentDescription = "有 $count 个未完成任务" },
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = Color.White,
                )
            }
        }
    }
}

@Composable
private fun TaskStrip(task: TaskRecord, activeCount: Int, open: () -> Unit) {
    val label = when (task.status) {
        TaskStatus.RUNNING -> if (task.progress > 0f) "处理中  ${task.percent}" else "正在处理"
        TaskStatus.QUEUED -> "等待处理"
        TaskStatus.SUCCESS -> "已保存"
        TaskStatus.PARTIAL -> "${task.savedLabel} · 有提示"
        TaskStatus.CANCELLED -> "已取消"
        TaskStatus.FAILED -> "导出失败"
    }
    Row(
        Modifier.fillMaxWidth()
            .clickable(role = Role.Button, onClick = open)
            .heightIn(min = 64.dp)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(29.dp), contentAlignment = Alignment.Center) {
            if (task.status == TaskStatus.RUNNING && task.progress > 0f) {
                CircularProgressIndicator(
                    progress = { task.progress },
                    modifier = Modifier.size(23.dp),
                    strokeWidth = 3.dp,
                    trackColor = colors.surfaceVariant,
                )
            } else if (task.active) {
                CircularProgressIndicator(Modifier.size(23.dp), strokeWidth = 2.dp)
            } else {
                Icon(
                    if (task.status == TaskStatus.SUCCESS) Icons.Rounded.CheckCircle
                    else Icons.Rounded.Info,
                    null,
                    tint = if (task.status == TaskStatus.FAILED) colors.error else colors.onSurface,
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                label + if (activeCount > 1) "  ·  ${activeCount - 1} 个排队中" else "",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Small(task.title, lines = 1)
        }
        Icon(Icons.Rounded.ChevronRight, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
    }
}
