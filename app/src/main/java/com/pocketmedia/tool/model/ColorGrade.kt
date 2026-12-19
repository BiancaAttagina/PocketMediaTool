package com.pocketmedia.tool.model

import java.io.InputStream
import kotlin.math.pow

enum class Look(val title: String) {
    NONE("原色"),
    CAMERA("跟随相机"),
    ST("ST 标准"),
    PT("PT 人像"),
    NT("NT 中性"),
    VV("VV 鲜艳"),
    VV2("VV2 浓郁"),
    FL("FL 胶片"),
    FL2("FL2 柔和"),
    FL3("FL3 明快"),
    IN("IN 哑光"),
    SH("SH 清透"),
    BW("BW 黑白"),
    SE("SE 棕褐"),
    X("哈苏自然"),
    M("徕卡经典"),
    NEG("暖调负片"),
    SLIDE("日光反转"),
    SILVER("银盐黑白"),
    CUSTOM("自定义");

    companion object {
        fun recorded(name: String?): Look? =
            when (name?.uppercase()) {
                "STANDARD" -> ST
                "PORTRAIT" -> PT
                "NEUTRAL" -> NT
                "VIVID" -> VV
                "B&W",
                "BLACK & WHITE",
                "BLACKANDWHITE" -> BW
                "SEPIA" -> SE
                else -> entries.firstOrNull { it in ST..SE && it.name == name?.uppercase() }
            }
    }
}

data class Grade(val look: Look = Look.NONE, val strength: Int = 100, val custom: Cube? = null) {
    fun resolve(name: String?) = if (look == Look.CAMERA) Look.recorded(name) ?: Look.NONE else look

    fun cubeFor(resolved: Look): Cube? =
        when {
            strength == 0 || resolved == Look.NONE -> null
            resolved == Look.CUSTOM -> requireNotNull(custom)
            else -> builtIn.getValue(resolved).value
        }
}

// RGB, red varies fastest. Accept only display-referred 3D tables with a unit input domain.
class Cube(val size: Int, val rgb: FloatArray) {
    init {
        require(size in 2..65 && rgb.size == 3 * size * size * size)
    }

    companion object {
        fun read(stream: InputStream): Cube {
            val cap = 16 * 1024 * 1024
            val bytes = java.io.ByteArrayOutputStream()
            val block = ByteArray(8192)
            while (true) {
                val n = stream.read(block)
                if (n < 0) break
                require(n > 0 && bytes.size() + n <= cap)
                bytes.write(block, 0, n)
            }
            val space = Regex("\\s+")
            var size = 0
            var values = FloatArray(0)
            var pos = 0
            val headers = mutableSetOf<String>()
            bytes.toString("UTF-8").removePrefix("\uFEFF").lineSequence().forEach { row ->
                require(row.length <= 1024)
                val s = row.substringBefore('#').trim()
                if (s.isEmpty()) return@forEach
                val fields = s.split(space)
                val key = fields.first()
                if (key.first().isLetter()) require(pos == 0 && headers.add(key))
                when (key) {
                    "TITLE" -> Unit
                    "LUT_3D_SIZE" -> {
                        require(fields.size == 2)
                        size = fields[1].toInt()
                        require(size in 2..65)
                        values = FloatArray(3 * size * size * size)
                    }
                    "DOMAIN_MIN",
                    "DOMAIN_MAX" ->
                        require(
                            fields.size == 4 &&
                                fields.drop(1).all {
                                    it.toFloat() == (if (key == "DOMAIN_MIN") 0f else 1f)
                                }
                        )
                    "LUT_3D_INPUT_RANGE" ->
                        require(
                            fields.size == 3 &&
                                fields[1].toFloat() == 0f &&
                                fields[2].toFloat() == 1f
                        )
                    else -> {
                        require(fields.size == 3 && pos + 3 <= values.size)
                        fields.forEach {
                            val v = it.toFloat()
                            require(v.isFinite() && v in -16f..16f)
                            values[pos++] = v
                        }
                    }
                }
            }
            require(pos == values.size)
            return Cube(size, values)
        }
    }
}

// Only build a given sampled table once, including during slider drags.
private val builtIn =
    Look.entries
        .filter { it in Look.ST..Look.SILVER }
        .associateWith { look -> lazy { buildLook(look) } }

// Independent sRGB creative treatments. Only X and M use Hncs tone parameters.
private data class Recipe(
    val contrast: Double,
    val saturation: Double,
    val lift: Double = 0.0,
    val warmth: Double = 0.0,
    val coolShadows: Double = 0.0,
    val exposure: Double = 0.0,
)

private fun buildLook(look: Look): Cube {
    val recipe =
        when (look) {
            Look.ST -> Recipe(.09, 1.04)
            Look.PT -> Recipe(-.12, .91, .015, .022, 0.0, .035)
            Look.NT -> Recipe(-.22, .83, .01)
            Look.VV -> Recipe(.23, 1.25)
            Look.VV2 -> Recipe(.38, 1.38, 0.0, .012)
            Look.FL -> Recipe(.31, .78, .03, .032, .048)
            Look.FL2 -> Recipe(.14, .69, .065, .014, .04)
            Look.FL3 -> Recipe(.27, .96, .025, .035, .02, .035)
            Look.IN -> Recipe(-.18, .74, .09, .014, .025)
            Look.SH -> Recipe(-.24, .85, .04, -.015, .02, .068)
            Look.BW -> Recipe(.22, 0.0)
            Look.SE -> Recipe(.1, 0.0, .04, .10)
            Look.NEG -> Recipe(.17, .86, .065, .062, .038, .013)
            Look.SLIDE -> Recipe(.48, 1.22, 0.0, .018, .052)
            Look.SILVER -> Recipe(.65, 0.0, .035)
            Look.X,
            Look.M -> null
            else -> error("No built-in curve")
        }
    val n = 33
    val out = FloatArray(n * n * n * 3)
    var i = 0
    for (b in 0 until n) for (g in 0 until n) for (r in 0 until n) {
        val red = r / 32.0
        val green = g / 32.0
        val blue = b / 32.0
        if (recipe == null) {
            labTone(red, green, blue, look == Look.X, out, i)
            i += 3
            continue
        }
        val y =
            if (look == Look.SILVER) .35 * red + .56 * green + .09 * blue
            else .2126 * red + .7152 * green + .0722 * blue
        with(recipe) {
            val tone = y + y * (1 - y) * ((2 * y - 1) * contrast + 4 * exposure) + lift * (1 - y)
            val tint = warmth * y * (1.45 - y) - coolShadows * (1 - y) * (1 - y)
            out[i++] = (tone + (red - y) * saturation + tint).toFloat()
            out[i++] = (tone + (green - y) * saturation - .12 * tint).toFloat()
            out[i++] = (tone + (blue - y) * saturation - 1.23 * tint).toFloat()
        }
    }
    return Cube(n, out)
}

// Adapted from songjiun10-collab/Hncs (MIT). Map L* in D65 Lab, holding a* and b*
// constant. Omit spatial CLAHE so thumbnails and full images share the same LUT.
private fun labTone(r: Double, g: Double, b: Double, xSeries: Boolean, out: FloatArray, i: Int) {
    fun linear(v: Double) = if (v <= .04045) v / 12.92 else ((v + .055) / 1.055).pow(2.4)
    fun encode(v: Double) =
        (if (v <= .0031308) v * 12.92 else 1.055 * v.pow(1 / 2.4) - .055).toFloat()
    fun f(v: Double) = if (v > 216.0 / 24389) Math.cbrt(v) else (841.0 / 108) * v + 4.0 / 29
    fun inv(v: Double) = if (v > 6.0 / 29) v * v * v else (v - 4.0 / 29) * 108 / 841
    val rr = linear(r)
    val gg = linear(g)
    val bb = linear(b)
    val fx = f((.4124564 * rr + .3575761 * gg + .1804375 * bb) / .95047)
    val fy = f(.2126729 * rr + .7151522 * gg + .072175 * bb)
    val fz = f((.0193339 * rr + .119192 * gg + .9503041 * bb) / 1.08883)
    val l = ((116 * fy - 16) / 100).coerceIn(0.0, 1.0)
    val v = if (xSeries) l.pow(.8) else l
    val start = if (xSeries) .5 else .78
    val white = if (xSeries) 1.0 else 229.8 / 255
    val tone =
        when {
            v < .1 && !xSeries -> v + (1 - 10 * v) * 9.2 / 255
            v > start -> {
                val t = (v - start) / (1 - start)
                start + t * t * (3 - 2 * t) * (white - start)
            }
            else -> v
        }
    val d = (tone - l) * 100 / 116
    val x = inv(fx + d) * .95047
    val y = inv(fy + d)
    val z = inv(fz + d) * 1.08883
    out[i] = encode(3.2404542 * x - 1.5371385 * y - .4985314 * z)
    out[i + 1] = encode(-.969266 * x + 1.8760108 * y + .041556 * z)
    out[i + 2] = encode(.0556434 * x - .2040259 * y + 1.0572252 * z)
}
