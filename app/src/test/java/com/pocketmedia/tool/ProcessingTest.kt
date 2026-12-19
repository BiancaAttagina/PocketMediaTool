package com.pocketmedia.tool

import com.pocketmedia.tool.engine.*
import com.pocketmedia.tool.model.*
import org.junit.Assert.*
import org.junit.Test

class ProcessingTest {
    private fun cut(time: Long, mode: SplitMode, start: Long = 0, end: Long = 0) =
        computeSegments(MediaInfo(durationMs = time), mode, start, end, 1, 7, 1024, 125000)

    @Test
    fun keepLastFrame() {
        for (mode in listOf(SplitMode.BY_COUNT, SplitMode.BY_DURATION, SplitMode.BY_MAX_SIZE)) {
            for (duration in listOf(111111L, 201008L, 201000L, 7832L)) {
                val parts = cut(duration, mode)
                assertEquals(0L, parts.first().first)
                assertEquals(duration, parts.last().second)
                assertTrue(parts.zipWithNext().all { (a, b) -> a.second == b.first })
                assertTrue(parts.all { it.second > it.first })
            }
        }
        assertEquals(201, cut(201008, SplitMode.BY_DURATION).size)
    }

    @Test
    fun rejectInvalidCut() {
        assertThrows(IllegalArgumentException::class.java) { cut(1000, SplitMode.RANGE, 999, 1100) }
        assertThrows(IllegalArgumentException::class.java) { cut(1000, SplitMode.RANGE, 900, 800) }
        assertThrows(IllegalArgumentException::class.java) { cut(30, SplitMode.BY_COUNT) }
        assertThrows(IllegalArgumentException::class.java) { cut(600000, SplitMode.BY_DURATION) }
    }

    @Test
    fun longPicture() {
        val list =
            imageRanges(
                300,
                13007,
                ImageTaskConfig(sliceMode = ImageSliceMode.BY_HEIGHT, sliceHeightPx = 100),
            )
        assertEquals(131, list.size)
        assertEquals(13006, list.last().last)
        assertEquals((0 until 13007).toList(), list.flatten())
        val small =
            imageRanges(
                123,
                17,
                ImageTaskConfig(sliceMode = ImageSliceMode.BY_COUNT, sliceCount = 5),
            )
        assertEquals(5, small.size)
        assertEquals((0 until 17).toList(), small.flatten())
        assertThrows(IllegalArgumentException::class.java) {
            imageRanges(
                10,
                50000,
                ImageTaskConfig(sliceMode = ImageSliceMode.BY_HEIGHT, sliceHeightPx = 64),
            )
        }
    }

    @Test
    fun times() {
        assertEquals(62003L, Formatters.parseTimeToMs("1:02.003"))
        assertEquals(3662100L, Formatters.parseTimeToMs("1:01:02.1"))
        listOf("-2", "1:65", "1:2:3:4", "NaN", "Infinity", "", ":30", "1:60:10").forEach {
            assertNull(Formatters.parseTimeToMs(it))
        }
    }

    @Test
    fun exposureDefaults() {
        assertEquals(0, RawTaskConfig().exposureTenths)
        assertTrue(RawTaskConfig().autoEnhance)
        assertEquals("0 EV", evLabel(0))
        assertEquals("+0.1 EV", evLabel(1))
        assertEquals("-3.0 EV", evLabel(-30))
    }

    @Test
    fun stableVersions() {
        assertEquals(20000, versionCode("v2.0.0"))
        assertEquals(21010, versionCode("v2.10.10"))
        assertTrue(versionCode("v2.10.1")!! > versionCode("v2.9.99")!!)
        listOf("latest", "v2.2.0-beta", "v2.100.0", "garbage", "v2").forEach {
            assertNull(versionCode(it))
        }
    }
}
