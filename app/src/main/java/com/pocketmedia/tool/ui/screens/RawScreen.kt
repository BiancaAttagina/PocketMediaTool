package com.pocketmedia.tool.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.*
import com.pocketmedia.tool.engine.ImageProcessor
import com.pocketmedia.tool.engine.applyGrade
import com.pocketmedia.tool.model.*
import com.pocketmedia.tool.ui.*
import com.pocketmedia.tool.ui.components.*
import kotlin.math.roundToInt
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
            { if (it == RawDecodeMode.AUTO_DEVELOP) "完整显影" else "机内预览" },
        ) {
            d.raw = c.copy(decodeMode = it)
        }
        if (file != null)
            key(file, c.decodeMode, c.useCameraWb, c.autoEnhance) {
                Proof(file, c, d.files.size > 1, d)
            }
        else
            Small(
                if (!embedded) "选择原片后可预览相机风格、胶片或导入 LUT。" else "按机内 JPEG 尺寸导出。没有可用预览时改用原色显影。",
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
    var compare by remember(grade) { mutableStateOf(false) }
    val photo = proof?.image
    val current by
        produceState<Result<Bitmap>?>(null, photo, grade) {
            if (photo != null)
                value =
                    withContext(Dispatchers.Default) {
                        runCatching {
                            if (look == Look.NONE || grade.strength == 0) photo
                            else {
                                delay(45)
                                checkNotNull(photo.copy(Bitmap.Config.ARGB_8888, true)).also {
                                    applyGrade(it, grade, look)
                                }
                            }
                        }
                    }
        }
    Box(
        Modifier.fillMaxWidth()
            .padding(top = 10.dp)
            .height(212.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xff17201e)),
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
        if (preview?.isFailure == true || current?.isFailure == true)
            Text(
                "预览失败，可切换模式重试",
                color = Color.White,
                modifier = Modifier.background(Color.Black.copy(.75f)).padding(10.dp),
            )
        else if (current == null)
            CircularProgressIndicator(Modifier.size(26.dp), color = Color.White, strokeWidth = 2.dp)
        if (look != Look.NONE && photo != null && grade.strength > 0)
            TextButton(
                { compare = !compare },
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp),
                colors =
                    ButtonDefaults.textButtonColors(
                        containerColor = Color.Black.copy(.64f),
                        contentColor = Color.White,
                    ),
            ) {
                Text(if (compare) "看效果" else "看原色")
            }
    }
    if (proof != null) {
        val style = proof.style?.let { Look.recorded(it)?.title ?: it }
        Small(
            listOfNotNull(
                    if (batch) "首张" else null,
                    proof.camera.takeIf { it.isNotBlank() },
                    style?.let { "机内 $it" },
                    proof.source,
                )
                .joinToString(" · "),
            Modifier.padding(vertical = 9.dp),
        )
    }
    if (!embedded) Looks(d, proof)
    else Small("按内嵌 JPEG 尺寸导出，缺少预览的原片改用原色显影。", Modifier.padding(bottom = 6.dp))
}

@Composable
private fun Looks(d: Draft, proof: ImageProcessor.RawPreview?) {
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
    val photo = proof?.image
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
                    color = if (active) colors.primary else colors.surfaceVariant,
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
                            color = if (active) colors.onPrimary else colors.onSurface,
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
            Slider(
                grade.strength.toFloat(),
                { d.raw = d.raw.copy(grade = grade.copy(strength = it.roundToInt())) },
                Modifier.weight(1f),
                valueRange = 0f..100f,
            )
            Small("${grade.strength}%")
        }
    if (group == 1) Small("创意外观模拟。跟随相机会逐张匹配，无法识别时用原色。") else if (group == 0) Small("哈苏与徕卡为开源曲线模拟。")
}
