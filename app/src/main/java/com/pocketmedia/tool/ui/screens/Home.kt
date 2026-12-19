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
import androidx.compose.ui.layout.ContentScale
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
                    tools.indexOf(vm.category).toFloat(),
                    animationSpec = tween(200),
                    label = "当前文件类型",
                )
            val ink = colors.onSurface
            val track = maxWidth / tools.size
            Box(
                Modifier.matchParentSize()
                    .offset { IntOffset((track * mark).roundToPx(), 0) }
                    .wrapContentWidth(Alignment.Start)
                    .width(track)
                    .background(ink, CircleShape)
            )
            Row(Modifier.fillMaxWidth().selectableGroup()) {
                tools.forEachIndexed { i, type ->
                    val active = vm.category == type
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
                                MediaTab.RAW -> Icons.Outlined.Camera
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
    BoxWithConstraints(Modifier.fillMaxSize().background(colors.surface)) {
        val height = maxHeight
        val wide = maxWidth > 660.dp && maxWidth > maxHeight
        val compact = height < 610.dp
        val row =
            when {
                compact && items.size >= 5 -> 60.dp
                compact -> 65.dp
                else -> 79.dp
            }
        val active = tasks.filter { it.active }
        val space = if (active.isNotEmpty()) 53.dp else 0.dp
        val heroH by
            animateDpAsState(
                (height - row * items.size - space - 18.dp).coerceIn(
                    if (compact) 175.dp else 220.dp,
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
                if (active.isNotEmpty()) {
                    val task =
                        active.firstOrNull { it.status == TaskStatus.RUNNING } ?: active.first()
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable { vm.result(task.id) }
                            .heightIn(min = 52.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text(
                            "处理中 · " + task.title,
                            Modifier.weight(1f).padding(horizontal = 12.dp),
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "${(task.progress*100).toInt()}%",
                            fontSize = 14.sp,
                            color = colors.primary,
                        )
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
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.Center,
                ) {
                    menu()
                }
            }
        } else {
            val scroll = rememberScrollState()
            LaunchedEffect(type) { scroll.scrollTo(0) }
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
                        .35f to Color.Transparent,
                        .55f to Color.Transparent,
                        1f to Color.Black.copy(.78f),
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
                FrostButton({ vm.navigate(Page.TASKS) }) {
                    Icon(Icons.Rounded.History, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("处理记录", fontWeight = FontWeight.Medium, fontSize = 14.sp)
                    if (tasks.any { it.active })
                        Text(" ${tasks.count{it.active}}", fontWeight = FontWeight.Bold)
                }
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
            Text(op.title, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 23.sp)
            Small(op.hint)
        }
        Icon(Icons.Rounded.ChevronRight, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
    }
}
