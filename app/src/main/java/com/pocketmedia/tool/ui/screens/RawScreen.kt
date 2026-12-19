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
fun RawScreen(d: Draft) {
    val c = d.raw
    val file = d.files.firstOrNull()
    val embedded = c.decodeMode == RawDecodeMode.EMBEDDED_FIRST
    Panel {
        Choices(
            RawDecodeMode.entries,
            c.decodeMode,
            { if (it == RawDecodeMode.AUTO_DEVELOP) "RAW 原片" else "机内照片" },
        ) {
            d.raw = c.copy(decodeMode = it)
        }
        if (file != null)
            key(file, c.decodeMode, c.useCameraWb, c.autoEnhance) {
                Proof(file, c, d.files.size > 1, d)
            }
        else
            Small(
                if (!embedded) "可调整曝光、套用风格或导入 LUT。" else "导出相机内嵌的 JPEG，缺少时改用 RAW。",
                Modifier.padding(vertical = 10.dp),
            )
    }
    Panel { PictureOptions(d) }
    PictureAdvanced(d)
}

@Composable
private fun Proof(file: SelectedFile, c: RawTaskConfig, batch: Boolean, d: Draft) {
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
        Modifier.fillMaxWidth()
            .padding(top = 10.dp)
            .height(212.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.Black),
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
                "预览失败，可切换模式重试",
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
            Modifier.fillMaxWidth().heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Small(description, Modifier.weight(1f))
            if (photo != null && (ev != 0 || (look != Look.NONE && grade.strength > 0)))
                TextButton({ compare = !compare }, contentPadding = PaddingValues(0.dp)) {
                    Text(if (compare) "看效果" else "看原图", fontSize = 14.sp)
                }
        }
    }
    if (!embedded) {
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
                Modifier.widthIn(min = 78.dp).semantics { contentDescription = "曝光归零" },
                contentPadding = PaddingValues(0.dp),
            ) {
                if (ev != 0) Icon(Icons.Rounded.Replay, null, Modifier.size(16.dp))
                Text(evLabel(ev), fontSize = 14.sp)
            }
        }
        Looks(d, proof, ungraded)
    } else Small("按内嵌 JPEG 的尺寸导出，缺少时改用 RAW。", Modifier.padding(bottom = 6.dp))
}

@Composable
private fun Looks(d: Draft, proof: ImageProcessor.RawPreview?, photo: Bitmap?) {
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
    Choices(listOf(0, 1, 2), group, { listOf("胶片", "索尼", "LUT")[it] }) { group = it }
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
            Modifier.fillMaxWidth().padding(vertical = 10.dp),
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
                    modifier = Modifier.width(85.dp).semantics { selected = active },
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        image?.let {
                            Image(
                                it.asImageBitmap(),
                                null,
                                Modifier.padding(3.dp)
                                    .fillMaxWidth()
                                    .height(52.dp)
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
