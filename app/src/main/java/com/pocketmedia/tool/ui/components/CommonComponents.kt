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
val panelShape = RoundedCornerShape(16.dp)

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
fun Advanced(content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Panel {
        Line("更多设置", icon = Icons.Rounded.Tune, action = { open = !open }) {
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
                Modifier.size(25.dp),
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
fun <T> Pick(
    label: String,
    values: List<T>,
    selected: T,
    name: (T) -> String = { it.toString() },
    change: (T) -> Unit,
) {
    var show by remember { mutableStateOf(false) }
    Line(label, value = name(selected), action = { show = true })
    if (show)
        AlertDialog(
            onDismissRequest = { show = false },
            title = { Heading(label) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    values.forEach { v ->
                        Line(
                            name(v),
                            action = {
                                change(v)
                                show = false
                            },
                        ) {
                            RadioButton(selected == v, null)
                        }
                    }
                }
            },
            confirmButton = { TextButton({ show = false }) { Text("取消") } },
        )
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
fun Target(bytes: Long, minKb: Int = 32, label: String = "目标大小", change: (Long) -> Unit) {
    val current =
        java.math.BigDecimal.valueOf(bytes)
            .divide(java.math.BigDecimal.valueOf(1048576), 5, java.math.RoundingMode.HALF_UP)
            .stripTrailingZeros()
            .toPlainString()
    Entry(
        label,
        current,
        "MB",
        "可输入小数，最小 $minKb KB，最大 4096 MB",
        valid = {
            it.matches(Regex("[0-9]+([.][0-9]{1,5})?")) && it.toDouble() in minKb / 1024.0..4096.0
        },
    ) {
        change((it.toDouble() * 1048576).toLong())
    }
    Choices(
        if (minKb < 256) listOf(0.5, 1.0, 2.0, 5.0) else listOf(5.0, 10.0, 25.0, 50.0),
        bytes / 1048576.0,
        { if (it < 1) "512 KB" else "${it.toInt()} MB" },
    ) {
        change((it * 1048576).toLong())
    }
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
