package com.pocketmedia.tool.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.pocketmedia.tool.model.*
import kotlin.math.roundToInt

val colors
    @Composable get() = MaterialTheme.colorScheme
val panelShape = RoundedCornerShape(22.dp)

@Composable
fun Small(text: String, modifier: Modifier = Modifier, lines: Int = Int.MAX_VALUE) {
    Text(
        text,
        modifier,
        color = colors.onSurfaceVariant,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        maxLines = lines,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun Heading(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, fontSize = 19.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold)
}

@Composable
fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = panelShape, color = colors.surface) {
        Column(Modifier.padding(horizontal = 17.dp, vertical = 8.dp), content = content)
    }
}

@Composable
fun Line(
    label: String,
    detail: String? = null,
    icon: ImageVector? = null,
    value: String? = null,
    action: (() -> Unit)? = null,
    checkedState: Boolean? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth()
            .then(
                if (action == null) Modifier
                else
                    Modifier.clickable(
                            role = if (checkedState != null) Role.Switch else Role.Button,
                            onClick = action,
                        )
                        .semantics {
                            if (checkedState != null)
                                toggleableState = ToggleableState(checkedState)
                        }
            )
            .heightIn(min = 56.dp)
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(22.dp), tint = colors.onSurfaceVariant)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium)
            if (!detail.isNullOrBlank()) Small(detail)
        }
        if (value != null)
            Text(
                value,
                Modifier.widthIn(max = 148.dp),
                color = colors.onSurfaceVariant,
                fontSize = 15.sp,
                lineHeight = 21.sp,
                fontWeight = FontWeight.Normal,
            )
        if (trailing != null) trailing()
        else if (action != null)
            Icon(
                Icons.Rounded.ChevronRight,
                null,
                Modifier.size(20.dp),
                tint = colors.onSurfaceVariant,
            )
    }
}

@Composable
fun Toggle(label: String, checked: Boolean, detail: String? = null, change: (Boolean) -> Unit) {
    Line(label, detail, action = { change(!checked) }, checkedState = checked) {
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors =
                SwitchDefaults.colors(
                    uncheckedThumbColor = androidx.compose.ui.graphics.Color.White,
                    uncheckedTrackColor = colors.outlineVariant,
                    uncheckedBorderColor = androidx.compose.ui.graphics.Color.Transparent,
                    checkedThumbColor = androidx.compose.ui.graphics.Color.White,
                ),
        )
    }
}

@Composable
fun Advanced(title: String = "更多设置", content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Panel {
        Line(title, icon = Icons.Rounded.Tune, action = { open = !open }) {
            Icon(
                if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                if (open) "收起" else "展开",
            )
        }
        AnimatedVisibility(open) {
            Column {
                HorizontalDivider(color = colors.outlineVariant)
                content()
            }
        }
    }
}

@Composable
fun <T> Choices(
    values: List<T>,
    selected: T,
    name: (T) -> String = { it.toString() },
    change: (T) -> Unit,
) {
    BoxWithConstraints(
        Modifier.fillMaxWidth()
            .padding(vertical = 5.dp)
            .background(colors.surfaceVariant, RoundedCornerShape(11.dp))
            .padding(3.dp)
    ) {
        val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
        val widest =
            values.maxOfOrNull { v -> name(v).sumOf { if (it.code > 127) 14L else 8L } } ?: 0L
        val perRow =
            if ((widest * scale + 8) * values.size <= maxWidth.value) values.size
            else if (values.size > 2 && maxWidth.value >= 2 * (widest * scale + 9)) 2 else 1
        Column {
            values.chunked(perRow.coerceAtLeast(1)).forEach { part ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    part.forEach { v ->
                        val on = selected == v
                        Surface(
                            onClick = { change(v) },
                            modifier =
                                Modifier.weight(1f).fillMaxHeight().semantics {
                                    this.selected = on
                                },
                            shape = RoundedCornerShape(9.dp),
                            shadowElevation = if (on) 1.dp else 0.dp,
                            color =
                                if (on) colors.surface
                                else androidx.compose.ui.graphics.Color.Transparent,
                            contentColor = if (on) colors.onSurface else colors.onSurfaceVariant,
                        ) {
                            Box(
                                Modifier.heightIn(min = 42.dp)
                                    .padding(horizontal = 2.dp, vertical = 5.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    name(v),
                                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                                    fontSize = 14.sp,
                                    lineHeight = 18.sp,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun Adjust(
    label: String,
    value: Int,
    range: IntRange,
    modifier: Modifier = Modifier,
    change: (Int) -> Unit,
) {
    Slider(
        value.toFloat(),
        { change(it.roundToInt()) },
        modifier.heightIn(min = 48.dp).semantics { contentDescription = label },
        valueRange = range.first.toFloat()..range.last.toFloat(),
        thumb = {
            Surface(
                Modifier.size(24.dp),
                shape = androidx.compose.foundation.shape.CircleShape,
                color = androidx.compose.ui.graphics.Color.White,
                shadowElevation = 3.dp,
                border = BorderStroke(.5.dp, androidx.compose.ui.graphics.Color(0x22000000)),
            ) {}
        },
        track = {
            val fraction = (value - range.first).toFloat() / (range.last - range.first)
            Box(
                Modifier.fillMaxWidth()
                    .height(4.dp)
                    .background(colors.outlineVariant, RoundedCornerShape(4.dp))
            ) {
                Box(
                    Modifier.fillMaxHeight()
                        .fillMaxWidth(fraction.coerceIn(0f, 1f))
                        .background(colors.primary, RoundedCornerShape(4.dp))
                )
                if (range.first < 0)
                    Box(
                        Modifier.align(Alignment.Center)
                            .width(2.dp)
                            .height(4.dp)
                            .background(colors.onSurface)
                    )
            }
        },
    )
}

@Composable
fun PrimaryAction(
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    action: () -> Unit,
) {
    Button(
        onClick = action,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp),
        shape = androidx.compose.foundation.shape.CircleShape,
        colors =
            ButtonDefaults.buttonColors(
                containerColor = colors.onSurface,
                contentColor = colors.surface,
            ),
    ) {
        Text(label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun GroupLabel(label: String) {
    Text(
        label,
        Modifier.padding(start = 6.dp, top = 8.dp, bottom = 2.dp),
        color = colors.onSurfaceVariant,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
    )
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun ActionSheet(title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = state,
        containerColor = colors.surface,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
    ) {
        Column(
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 26.dp)
        ) {
            Heading(title, Modifier.padding(bottom = 12.dp))
            content()
        }
    }
}

@Composable
fun <T> Pick(
    label: String,
    values: List<T>,
    selected: T,
    name: (T) -> String = { it.toString() },
    change: (T) -> Unit,
) {
    var show by rememberSaveable { mutableStateOf(false) }
    Line(label, value = name(selected), action = { show = true })
    if (show)
        ActionSheet(label, { show = false }) {
            values.forEach { v ->
                Line(
                    name(v),
                    action = {
                        change(v)
                        show = false
                    },
                ) {
                    if (selected == v) Icon(Icons.Rounded.Check, "已选", tint = colors.primary)
                }
            }
        }
}

@Composable
fun Entry(
    label: String,
    initial: String,
    suffix: String,
    hint: String,
    time: Boolean = false,
    valid: (String) -> Boolean,
    save: (String) -> Unit,
) {
    var show by rememberSaveable { mutableStateOf(false) }
    Line(label, value = "$initial $suffix".trim(), action = { show = true })
    if (show) {
        var text by rememberSaveable { mutableStateOf(initial) }
        AlertDialog(
            onDismissRequest = { show = false },
            title = { Heading(label) },
            text = {
                OutlinedTextField(
                    text,
                    { if (it.length <= 16) text = it },
                    singleLine = true,
                    keyboardOptions =
                        KeyboardOptions(
                            keyboardType = if (time) KeyboardType.Text else KeyboardType.Decimal
                        ),
                    suffix = { Text(suffix) },
                    supportingText = { Text(hint) },
                    isError = !valid(text),
                )
            },
            confirmButton = {
                TextButton(
                    {
                        save(text)
                        show = false
                    },
                    enabled = valid(text),
                ) {
                    Text("确定")
                }
            },
            dismissButton = { TextButton({ show = false }) { Text("取消") } },
        )
    }
}

@Composable
fun NumberLine(
    label: String,
    number: Int,
    range: IntRange,
    unit: String = "",
    save: (Int) -> Unit,
) {
    Entry(
        label,
        number.toString(),
        unit,
        "请输入 ${range.first} 至 ${range.last} 的整数",
        valid = { it.toIntOrNull() in range },
    ) {
        save(it.toInt())
    }
}

@Composable
fun Target(
    bytes: Long,
    minKb: Int = 32,
    label: String = "目标大小",
    source: Long = 0L,
    change: (Long) -> Unit,
) {
    SizeEntry(bytes, minKb, label, 1024L, change) { value, edit ->
        Line(label, value = value, action = edit)
    }
    val standard =
        if (minKb < 256) listOf(512L, 1024L, 2048L, 5120L)
        else listOf(5120L, 10240L, 25600L, 51200L)
    val presets =
        if (source > 0 && source < standard[2] * 1024) {
            listOf(.25, .5, .75)
                .map { (source * it / 1024).toLong().coerceAtLeast(minKb.toLong()) }
                .distinct()
        } else standard
    if (presets.size > 1)
        Choices(
            presets,
            bytes / 1024L,
            {
                if (it % 1024L == 0L) "${it/1024} MB"
                else if (it < 1024L) "$it KB" else Formatters.formatSize(it * 1024)
            },
        ) {
            change(it * 1024)
        }
    if (source > 0 && bytes >= source) Small("目标不小于原文件，导出后可能更大。", Modifier.padding(vertical = 4.dp))
}

@Composable
fun Scale(label: String, value: Int, range: IntRange, change: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(label, modifier = Modifier.widthIn(max = 104.dp), fontSize = 15.sp)
        Adjust(label, value, range, Modifier.weight(1f), change)
        Small(value.toString())
    }
}

@Composable
fun <T> FormatList(
    formats: List<T>,
    value: T,
    describe: (T) -> Pair<String, String>,
    choose: (T) -> Unit,
) {
    Text(
        "导出格式",
        Modifier.padding(top = 10.dp, bottom = 5.dp, start = 4.dp),
        color = colors.onSurfaceVariant,
        fontSize = 14.sp,
    )
    formats.forEach { item ->
        val (name, note) = describe(item)
        val on = item == value
        val shape = RoundedCornerShape(14.dp)
        Surface(
            onClick = { choose(item) },
            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp).semantics { selected = on },
            shape = shape,
            color = if (on) colors.onSurface else colors.surface,
            contentColor = if (on) colors.surface else colors.onSurface,
        ) {
            Row(
                Modifier.fillMaxWidth()
                    .heightIn(min = 54.dp)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    name,
                    Modifier.widthIn(min = 62.dp),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    note,
                    Modifier.weight(1f),
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = if (on) colors.surface.copy(.8f) else colors.onSurfaceVariant,
                )
                if (on) Icon(Icons.Rounded.Check, null, Modifier.size(20.dp))
            }
        }
    }
    Spacer(Modifier.height(6.dp))
}

@Composable
fun VideoQuality(crf: Int, update: (Int) -> Unit) {
    val level = 36 - crf
    Row(
        Modifier.fillMaxWidth().padding(top = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("视频画质", Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Medium)
        Small(
            when {
                level < 6 -> "较小文件"
                level < 14 -> "均衡"
                else -> "高画质"
            } + "  ·  CRF $crf"
        )
    }
    Adjust("视频画质", level, 0..20, Modifier.fillMaxWidth()) { update(36 - it) }
    Row(
        Modifier.fillMaxWidth().padding(bottom = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Small("更小")
        Small("更清晰")
    }
}


@Composable
internal fun SizeEntry(
    bytes: Long,
    minKb: Int,
    label: String,
    base: Long,
    change: (Long) -> Unit,
    display: @Composable (String, () -> Unit) -> Unit,
) {
    val kb = bytes < base * base
    fun amount(n: Long, small: Boolean) =
        java.math.BigDecimal.valueOf(n)
            .divide(
                java.math.BigDecimal.valueOf(if (small) base else base * base),
                6,
                java.math.RoundingMode.HALF_UP,
            )
            .stripTrailingZeros()
            .toPlainString()
    var open by rememberSaveable { mutableStateOf(false) }
    display(amount(bytes, kb) + if (kb) " KB" else " MB") { open = true }
    if (open) {
        var small by rememberSaveable { mutableStateOf(kb) }
        var text by rememberSaveable { mutableStateOf(amount(bytes, kb)) }
        val n =
            if (text.matches(Regex("[0-9]+([.][0-9]{1,6})?")))
                if (base == 1000L) {
                    val bytesEntered = text.toBigDecimal().movePointRight(if (small) 3 else 6)
                    if (bytesEntered > java.math.BigDecimal.valueOf(4096L * base * base)) 0L
                    else bytesEntered.toLong()
                } else Math.round(text.toDouble() * (if (small) base else base * base))
            else 0L
        val valid = n in (minKb * base)..(4096L * base * base)
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Heading(label) },
            text = {
                Column {
                    Choices(listOf(true, false), small, { if (it) "KB" else "MB" }) { next ->
                        if (n > 0 && small != next) text = amount(n, next)
                        small = next
                    }
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        text,
                        { if (it.length <= 16) text = it },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        suffix = { Text(if (small) "KB" else "MB") },
                        supportingText = { Text("最小 $minKb KB，最大 4096 MB") },
                        isError = !valid,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    {
                        change(n)
                        open = false
                    },
                    enabled = valid,
                ) {
                    Text("确定")
                }
            },
            dismissButton = { TextButton({ open = false }) { Text("取消") } },
        )
    }
}
