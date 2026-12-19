package com.pocketmedia.tool

import com.pocketmedia.tool.engine.*
import com.pocketmedia.tool.model.*
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test

class RawLookTest {
    @Test
    fun previewSampling() {
        assertEquals(1, previewSampleSize(1200, 800))
        assertEquals(4, previewSampleSize(7008, 4672))
        assertEquals(4, previewSampleSize(4672, 7008))
        assertEquals(8, previewSampleSize(9504, 6336))
    }

    @Test
    fun metadataAndBounds() {
        val f = File.createTempFile("sony", ".ARW")
        try {
            for (order in listOf(ByteOrder.BIG_ENDIAN, ByteOrder.LITTLE_ENDIAN)) {
                val b = ByteBuffer.allocate(180).order(order)
                fun entry(tag: Int, type: Int, size: Int, ptr: Int) {
                    b.putShort(tag.toShort()).putShort(type.toShort()).putInt(size).putInt(ptr)
                }
                b.putShort(if (order == ByteOrder.BIG_ENDIAN) 0x4d4d else 0x4949)
                    .putShort(42)
                    .putInt(8)
                    .putShort(2)
                entry(0x10f, 2, 5, 40)
                entry(0x8769, 4, 1, 50)
                b.position(40)
                b.put("SONY".toByteArray())
                b.position(50)
                b.putShort(1)
                entry(0x927c, 7, 90, 80)
                b.position(80)
                if (order == ByteOrder.BIG_ENDIAN) {
                    b.put("SONY DSC".toByteArray())
                    b.position(92)
                }
                b.putShort(1)
                entry(0xb020, 2, 16, 130)
                b.position(130)
                b.put("Vivid".toByteArray())
                f.writeBytes(b.array())
                assertEquals("Vivid", sonyStyle(f))
                f.writeBytes(b.array().copyOf(135))
                assertNull(sonyStyle(f))
                b.putInt(60, Int.MAX_VALUE)
                f.writeBytes(b.array())
                assertNull(sonyStyle(f))
            }
        } finally {
            f.delete()
        }
    }

    @Test
    fun mappingAndTone() {
        val auto = Grade(Look.CAMERA)
        assertEquals(Look.VV, auto.resolve("Vivid"))
        assertEquals(Look.BW, auto.resolve("BW"))
        assertEquals(Look.NONE, auto.resolve("unknown"))
        assertEquals(Look.NONE, auto.resolve(null))
        assertNull(Grade(Look.X, 0).cubeFor(Look.X))
        for (look in Look.entries.filter { it in Look.ST..Look.SILVER }) {
            val values = checkNotNull(Grade(look).cubeFor(look)).rgb
            assertTrue(values.all { it.isFinite() })
            if (look == Look.X || look == Look.M) {
                val scale = 33 * 33 + 33 + 1
                // Lab L* 90.11765 maps to sRGB 0.888875 on a neutral D65 patch.
                val whites = values.last()
                assertEquals(if (look == Look.M) .888875f else 1f, whites, .001f)
                assertTrue((0..31).all { values[it * scale * 3] <= values[(it + 1) * scale * 3] })
            }
        }
    }

    @Test
    fun cubeFiles() {
        val valid =
            "TITLE \"unit\"\nLUT_3D_SIZE 2\nDOMAIN_MIN 0 0 0\nDOMAIN_MAX 1 1 1\n# RGB\n" +
                "0 0 0\n".repeat(7) +
                "1 1 1"
        assertEquals(24, Cube.read(valid.byteInputStream()).rgb.size)
        listOf(
                "",
                valid.dropLast(3),
                valid + "\n1 1 1",
                valid.replace("SIZE 2", "SIZE 66"),
                valid.replace("DOMAIN_MAX 1", "DOMAIN_MAX 2"),
                valid.replace("0 0 0\n0", "NaN 0 0\n0"),
                valid.replace("3D", "1D"),
            )
            .forEach { assertTrue(runCatching { Cube.read(it.byteInputStream()) }.isFailure) }
    }

    @Test
    fun updatePolicy() {
        assertFalse(shouldOffer("v2.1.0", 20100, true, null))
        assertTrue(shouldOffer("v2.1.0", 20100, false, null))
        assertFalse(shouldOffer("v2.1.1", 20100, true, "v2.1.1"))
        assertTrue(shouldOffer("v2.1.2", 20100, true, "v2.1.1"))
        assertFalse(shouldOffer("v2.0.9", 20100, false, null))
        assertFalse(shouldOffer("v2.01.1", 20100, true, null))
        assertTrue(runCatching { apkUrl("v2.1.2/../../") }.isFailure)
        assertEquals("$RELEASES/download/v2.1.1/PocketMediaTool-v2.1.1.apk", apkUrl("v2.1.1"))
    }
}
