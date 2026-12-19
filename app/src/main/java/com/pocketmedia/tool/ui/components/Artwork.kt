package com.pocketmedia.tool.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import com.pocketmedia.tool.model.MediaTab
import kotlin.math.sin

/** Resolution-independent artwork, anchored on the right to keep text clear on small screens. */
@Composable
fun Landscape(modifier: Modifier) =
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawRect(Brush.verticalGradient(listOf(Color(0xff114C47), Color(0xff063B37))))
        val unit = minOf(w / 312f, h / 160f)
        translate(w - 320 * unit, h - 170 * unit) {
            scale(unit, unit, Offset.Zero) {
                fun polygon(color: Long, vararg points: Int) {
                    val p = Path()
                    p.moveTo(points[0].toFloat(), points[1].toFloat())
                    for (i in 2 until points.size step 2) p.lineTo(
                        points[i].toFloat(),
                        points[i + 1].toFloat(),
                    )
                    p.close()
                    drawPath(p, Color(color))
                }
                drawRect(
                    Brush.verticalGradient(listOf(Color(0xff317F76), Color(0xffFFDF99)), -5f, 110f),
                    Offset(-500f, -10f),
                    Size(820f, 180f),
                )
                drawCircle(Color(0x24FFEDBE), 42f, Offset(249f, 59f))
                drawCircle(Color(0xffffdc8e), 28f, Offset(249f, 59f))
                polygon(0xff84B6A1, 80, 115, 190, 64, 205, 72, 215, 67, 255, 94, 321, 50, 322, 122)
                polygon(0xff4F9588, 157, 108, 213, 88, 232, 93, 291, 47, 304, 52, 320, 35, 321, 114)
                polygon(
                    0xff266F67,
                    150,
                    108,
                    203,
                    100,
                    258,
                    84,
                    272,
                    85,
                    313,
                    60,
                    320,
                    59,
                    321,
                    115,
                )
                polygon(
                    0xff328478,
                    98,
                    124,
                    123,
                    63,
                    162,
                    71,
                    171,
                    79,
                    185,
                    80,
                    221,
                    101,
                    249,
                    110,
                    320,
                    121,
                )
                drawRect(
                    Brush.verticalGradient(
                        listOf(Color(0xff99D2B8), Color(0xff267D75)),
                        108f,
                        170f,
                    ),
                    Offset(0f, 108f),
                    Size(320f, 64f),
                )
                for (i in 0..24) {
                    val x = 251f + 12f * sin(i * 2.7f)
                    val span = (5 + i % 8).toFloat()
                    drawLine(
                        Color(0xA6FFE3A5),
                        Offset(x - span, 109f + i * 2f),
                        Offset(x + span, 109f + i * 2f),
                        1.1f,
                    )
                }
                for (i in 0..32) {
                    val x = (i * 47 % 170 + 150).toFloat()
                    drawLine(
                        Color(0x408BDECE),
                        Offset(x, 110f + i * 2),
                        Offset(x + 18f, 110f + i * 2),
                        1f,
                    )
                }
                polygon(0xff16574E, 225, 111, 281, 94, 298, 90, 322, 74, 325, 114)
                polygon(0xff10584E, 0, 52, 115, 66, 167, 92, 178, 105, 224, 124, 0, 143)
                fun tree(x: Float, y: Float, height: Float, color: Color) {
                    drawLine(color, Offset(x, y), Offset(x, y - height), height * .026f)
                    for (i in 1..5) {
                        val spread = height * (0.044f + .019f * i)
                        val top = y - height + (i - 1) * height * .14f
                        drawPath(
                            Path().apply {
                                moveTo(x, top)
                                lineTo(x - spread, top + height * .31f)
                                lineTo(x, top + height * .26f)
                                lineTo(x + spread, top + height * .31f)
                                close()
                            },
                            color,
                        )
                    }
                }
                for (i in 0..26) tree(
                    251f + i * 3f,
                    109f - i * .9f,
                    6f + (i * 37 % 11) + i * .5f,
                    Color(0xff16574E),
                )
                for (i in 0..30) tree(
                    123f + i * 3f,
                    99f + i * .84f,
                    (31 - i) * .67f + (i * 37 % 8),
                    Color(0xff10584E),
                )
                polygon(0xff073E39, 0, 87, 137, 112, 161, 134, 212, 151, 251, 173, 0, 174)
                for (i in 0..26) tree(
                    108f + i * 4f,
                    119f + i * 1.4f,
                    (27 - i) * 1.26f + (i * 17 % 16),
                    Color(0xff073E39),
                )
                polygon(0xff073E39, 248, 173, 275, 157, 301, 140, 323, 122, 323, 173)
                for (i in 0..15) tree(
                    273f + i * 3.5f,
                    165f - i * 1.9f,
                    12f + i * 2.7f + (i * 17 % 19),
                    Color(0xff073E39),
                )
                polygon(0xff0F443D, 222, 138, 245, 138, 241, 141, 226, 141)
                polygon(0xffFFF6DC, 235, 115, 235, 136, 223, 136)
                polygon(0xffFFC16D, 237, 121, 244, 136, 237, 136)
                for ((x, y) in listOf(212f to 41f, 201f to 49f, 278f to 26f)) {
                    drawPath(
                        Path().apply {
                            moveTo(x - 5, y - 2)
                            quadraticTo(x - 2, y - 2, x, y + 1)
                            quadraticTo(x + 1, y - 2, x + 5, y - 3)
                        },
                        Color(0xff164D47),
                        style = Stroke(1.4f, cap = StrokeCap.Round),
                    )
                }
            }
        }
        drawRect(
            Brush.horizontalGradient(
                0f to Color(0xff073E39),
                .39f to Color(0xff0B4942),
                .64f to Color.Transparent,
            )
        )
        if (h > 170 * unit)
            drawRect(
                Brush.verticalGradient(
                    listOf(Color(0xff114C47), Color.Transparent),
                    (h - 175 * unit).coerceAtLeast(0f),
                    h - 115 * unit,
                )
            )
    }

@Composable
fun ToolArt(tab: MediaTab, modifier: Modifier) =
    Canvas(modifier) {
        scale(size.minDimension / 64f, size.minDimension / 64f, Offset.Zero) {
            fun rect(c: Long, x: Float, y: Float, w: Float, h: Float, r: Float = 7f) =
                drawRoundRect(Color(c), Offset(x, y), Size(w, h), CornerRadius(r, r))
            fun play() =
                drawPath(
                    Path().apply {
                        moveTo(29f, 31f)
                        lineTo(42f, 39f)
                        lineTo(29f, 47f)
                        close()
                    },
                    Color.White,
                )
            when (tab) {
                MediaTab.IMAGE -> {
                    rotate(-13f, Offset(32f, 32f)) { rect(0xff8ACEAC, 7f, 8f, 43f, 42f) }
                    rotate(7f, Offset(32f, 32f)) {
                        rect(0xff197E69, 11f, 14f, 47f, 41f)
                        drawCircle(Color(0xffFCE2A1), 5f, Offset(43f, 25f))
                        drawPath(
                            Path().apply {
                                moveTo(15f, 46f)
                                lineTo(27f, 30f)
                                lineTo(38f, 42f)
                                lineTo(45f, 36f)
                                lineTo(54f, 49f)
                                lineTo(15f, 49f)
                                close()
                            },
                            Color(0xffC0F2D9),
                        )
                    }
                }
                MediaTab.VIDEO -> {
                    rect(0xff506DB6, 8f, 20f, 49f, 36f)
                    drawRect(Color(0xff395794), Offset(8f, 21f), Size(49f, 6f))
                    rotate(-13f, Offset(8f, 22f)) {
                        rect(0xff8EADF1, 8f, 12f, 49f, 10f, 3f)
                        for (i in 1..3) drawLine(
                            Color(0xffE0E9FF),
                            Offset(i * 12f + 3, 12f),
                            Offset(i * 12f + 8, 22f),
                            5f,
                        )
                    }
                    play()
                }
                MediaTab.AUDIO -> {
                    val waves = listOf(12, 30, 44, 23, 39, 52, 26, 15)
                    waves.forEachIndexed { index, v ->
                        rect(
                            if (index % 3 == 1) 0xffFFAC75 else 0xffDC653F,
                            5f + index * 7,
                            32f - v / 2f,
                            5f,
                            v.toFloat(),
                            3f,
                        )
                    }
                }
                MediaTab.RAW -> {
                    rect(0xffA38BCB, 18f, 9f, 27f, 15f, 5f)
                    rect(0xff735898, 5f, 17f, 54f, 36f)
                    drawCircle(Color(0xffDCC9FA), 15f, Offset(32f, 35f))
                    drawCircle(Color(0xff473667), 11f, Offset(32f, 35f))
                    drawCircle(Color.White, 4f, Offset(35f, 31f))
                    drawCircle(Color(0xffFDD58B), 2.5f, Offset(52f, 24f))
                }
                else -> Unit
            }
        }
    }
