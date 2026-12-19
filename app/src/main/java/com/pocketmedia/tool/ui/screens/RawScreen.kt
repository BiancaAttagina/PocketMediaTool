package com.pocketmedia.tool.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.*
import com.pocketmedia.tool.engine.ImageProcessor
import com.pocketmedia.tool.engine.RawNative
import com.pocketmedia.tool.engine.applyGrade
import com.pocketmedia.tool.engine.evLabel
import com.pocketmedia.tool.model.*
import com.pocketmedia.tool.ui.*
import com.pocketmedia.tool.ui.components.*
import kotlinx.coroutines.*

@Composable
fun RawScreen(vm: MainViewModel, pick: () -> Unit) {
    val d = vm.draft
    val c = d.raw
    val file = d.files.firstOrNull() ?: return
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxHeight < 540.dp
        val stageHeight = if (compact) 192.dp else (maxHeight * .41f).coerceIn(206.dp, 396.dp)
        val scroll = if (compact) Modifier.verticalScroll(rememberScrollState()) else Modifier
        Column(Modifier.fillMaxSize().then(scroll)) {
            Box(Modifier.padding(horizontal = 17.dp)) { FileHeader(vm, pick) }
            Spacer(Modifier.height(8.dp))
            key(file, c.decodeMode, c.useCameraWb, c.autoEnhance) {
                Proof(file, c, d.files.size > 1, d, stageHeight, compact)
            }
        }
    }
}

@Composable
private fun ColumnScope.Proof(
    file: SelectedFile,
    c: RawTaskConfig,
    batch: Boolean,
    d: Draft,
    stageHeight: Dp,
    compact: Boolean,
) {
    val context = LocalContext.current.applicationContext
    val embedded = c.decodeMode == RawDecodeMode.EMBEDDED_FIRST
    val preview by
        produceState<Result<ImageProcessor.RawPreview>?>(null) {
            value =
                withContext(Dispatchers.IO) {
                    val job = currentCoroutineContext()
                    runCatching {
                        ImageProcessor(context, { !job.isActive }, { _, _ -> }, {}).preview(file, c)
                    }
                }
        }
    val proof = preview?.getOrNull()
    val grade = if (embedded) Grade() else c.grade
    val look = grade.resolve(proof?.style)
    val ev = if (embedded) 0 else c.exposureTenths
    var compare by remember(grade, ev) { mutableStateOf(false) }
    val photo = proof?.image
    // Hold only the small proof in memory while dragging, not the full ARW.
    val exposed by
        produceState<Result<Bitmap>?>(null, photo, ev) {
            if (photo != null)
                value =
                    withContext(Dispatchers.Default) {
                        runCatching {
                            if (ev == 0) photo
                            else {
                                delay(8)
                                checkNotNull(photo.copy(Bitmap.Config.ARGB_8888, true)).also {
                                    check(
                                        RawNative.isLoaded &&
                                            RawNative.nativeExposure(it, ev, proof.native)
                                    )
                                }
                            }
                        }
                    }
        }
    val ungraded = exposed?.getOrNull()
    val current by
        produceState<Result<Bitmap>?>(null, ungraded, grade) {
            if (ungraded != null)
                value =
                    if (look == Look.NONE || grade.strength == 0) Result.success(ungraded)
                    else
                        withContext(Dispatchers.Default) {
                            runCatching {
                                checkNotNull(ungraded.copy(Bitmap.Config.ARGB_8888, true)).also {
                                    applyGrade(it, grade, look)
                                }
                            }
                        }
        }
    Box(
        Modifier.fillMaxWidth().height(stageHeight).background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        val image = if (compare) photo else current?.getOrNull() ?: photo
        if (image != null)
            Image(
                image.asImageBitmap(),
                if (compare) "原色预览" else "照片预览",
                Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
        if (preview?.isFailure == true || exposed?.isFailure == true || current?.isFailure == true)
            Text(
                "预览失败，请重选原片",
                color = Color.White,
                modifier = Modifier.background(Color.Black.copy(.75f)).padding(10.dp),
            )
        else if (current == null)
            CircularProgressIndicator(Modifier.size(26.dp), color = Color.White, strokeWidth = 2.dp)
    }
    val style = proof?.style?.let { Look.recorded(it)?.title ?: it }
    val description =
        listOfNotNull(
                if (batch) "首张" else null,
                proof?.camera?.takeIf { it.isNotBlank() },
                style?.let { "机内 $it" },
                proof?.source?.takeIf { it.isNotBlank() },
            )
            .joinToString(" · ")
    if (!embedded || description.isNotEmpty()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).heightIn(min = 45.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Small(description, Modifier.weight(1f), lines = 2)
            if (photo != null && (ev != 0 || (look != Look.NONE && grade.strength > 0)))
                TextButton({ compare = !compare }, contentPadding = PaddingValues(0.dp)) {
                    Text(if (compare) "看效果" else "看原图", fontSize = 14.sp)
                }
        }
    }
    var page by
        androidx.compose.runtime.saveable.rememberSaveable {
            mutableIntStateOf(if (embedded) 2 else 0)
        }
    if (!embedded)
        Box(Modifier.padding(horizontal = 18.dp)) {
            Choices(listOf(0, 1, 2), page, { listOf("调整", "风格", "导出设置")[it] }) { page = it }
        }
    key(page) {
        val scroll =
            if (compact) Modifier else Modifier.weight(1f).verticalScroll(rememberScrollState())
        Column(
            Modifier.fillMaxWidth().then(scroll).padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            when (page) {
                0 ->
                    Panel {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text("曝光", fontSize = 15.sp)
                            Adjust("曝光补偿", ev, -30..30, Modifier.weight(1f)) {
                                d.raw = d.raw.copy(exposureTenths = it)
                            }
                            TextButton(
                                { d.raw = d.raw.copy(exposureTenths = 0) },
                                Modifier.widthIn(min = 78.dp).semantics {
                                    contentDescription = "曝光归零"
                                },
                                contentPadding = PaddingValues(0.dp),
                            ) {
                                if (ev != 0) Icon(Icons.Rounded.Replay, null, Modifier.size(16.dp))
                                Text(evLabel(ev), fontSize = 14.sp)
                            }
                        }
                        HorizontalDivider(thickness = .5.dp, color = colors.outlineVariant)
                        Toggle("自动亮度", c.autoEnhance) { d.raw = d.raw.copy(autoEnhance = it) }
                        Toggle("使用相机白平衡", c.useCameraWb) { d.raw = d.raw.copy(useCameraWb = it) }
                    }
                1 -> Looks(d, proof, ungraded)
                else -> {
                    if (embedded) Small("按机内 JPEG 的尺寸导出，缺少时改用 RAW。", Modifier.padding(start = 4.dp))
                    Panel { PictureOptions(d) }
                    PictureAdvanced(d)
                    FolderHint(d)
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.Looks(d: Draft, proof: ImageProcessor.RawPreview?, photo: Bitmap?) {
    val grade = d.raw.grade
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var failure by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    val picker =
        rememberLauncherForActivityResult(OpenDocument()) { uri ->
            if (uri != null)
                scope.launch {
                    reading = true
                    failure = false
                    try {
                        val cube =
                            withContext(Dispatchers.IO) {
                                checkNotNull(context.contentResolver.openInputStream(uri))
                                    .use(Cube::read)
                            }
                        d.raw = d.raw.copy(grade = Grade(Look.CUSTOM, 100, cube))
                    } catch (e: Exception) {
                        failure = true
                    } finally {
                        reading = false
                    }
                }
        }
    var group by remember {
        mutableIntStateOf(
            when (grade.look) {
                Look.CUSTOM -> 2
                in Look.CAMERA..Look.SE -> 1
                else -> 0
            }
        )
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        listOf("胶片", "索尼", "LUT").forEachIndexed { index, title ->
            Column(
                Modifier.semantics { selected = index == group }
                    .clickable { group = index }
                    .heightIn(min = 43.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    title,
                    color = if (group == index) colors.onSurface else colors.onSurfaceVariant,
                    fontWeight =
                        if (index == group) androidx.compose.ui.text.font.FontWeight.Bold
                        else androidx.compose.ui.text.font.FontWeight.Normal,
                )
                Spacer(Modifier.height(5.dp))
                Box(
                    Modifier.width(22.dp)
                        .height(2.dp)
                        .background(if (index == group) colors.onSurface else Color.Transparent)
                )
            }
        }
    }
    if (group == 2) {
        Line(
            if (reading) "正在读取…" else "导入 .cube",
            "sRGB 三维 LUT · 2 至 65 阶 · 最大 16 MB",
            action = {
                if (!reading)
                    runCatching { picker.launch(arrayOf("*/*")) }.onFailure { failure = true }
            },
        )
        if (failure) Small("未导入。请检查文件权限、维度和 0–1 输入范围。")
    }
    val options =
        listOf(Look.NONE) +
            when (group) {
                0 -> Look.entries.filter { it in Look.X..Look.SILVER }
                1 -> Look.entries.filter { it in Look.CAMERA..Look.SE }
                else -> if (grade.custom == null) emptyList() else listOf(Look.CUSTOM)
            }
    val thumb =
        remember(photo) {
            photo?.let {
                Bitmap.createScaledBitmap(
                    it,
                    160,
                    (160L * it.height / it.width).coerceIn(1, 360).toInt(),
                    true,
                )
            }
        }
    key(group) {
        LazyRow(
            Modifier.fillMaxWidth().padding(vertical = 1.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(options, key = { it.name }) { look ->
                val active = grade.look == look
                val sample = grade.copy(look = look, strength = 100)
                val resolved = sample.resolve(proof?.style)
                val image by
                    produceState(thumb, thumb, resolved, sample.custom) {
                        value = thumb
                        if (thumb != null && resolved != Look.NONE)
                            value =
                                withContext(Dispatchers.Default) {
                                    runCatching {
                                            checkNotNull(thumb.copy(Bitmap.Config.ARGB_8888, true))
                                                .also { applyGrade(it, sample, resolved) }
                                        }
                                        .getOrNull()
                                }
                    }
                Surface(
                    onClick = { d.raw = d.raw.copy(grade = grade.copy(look = look)) },
                    shape = RoundedCornerShape(11.dp),
                    color = colors.surface,
                    border = if (active) BorderStroke(1.5.dp, colors.primary) else null,
                    modifier = Modifier.width(80.dp).semantics { selected = active },
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        image?.let {
                            Image(
                                it.asImageBitmap(),
                                null,
                                Modifier.padding(3.dp)
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                                contentScale = ContentScale.Crop,
                            )
                        }
                        Text(
                            look.title,
                            Modifier.padding(vertical = 6.dp),
                            fontSize = 13.sp,
                            color = if (active) colors.primary else colors.onSurface,
                        )
                    }
                }
            }
        }
    }
    if (grade.look != Look.NONE)
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Small(grade.look.title)
            Adjust("风格强度", grade.strength, 0..100, Modifier.weight(1f)) {
                d.raw = d.raw.copy(grade = grade.copy(strength = it))
            }
            Small("${grade.strength}%")
        }
    if (group == 1) Small("模拟机内风格，无法识别时保留原色。")
    else if (grade.look == Look.X || grade.look == Look.M) Small("哈苏、徕卡为模拟效果。")
}
