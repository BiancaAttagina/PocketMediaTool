package com.pocketmedia.tool

import com.pocketmedia.tool.engine.*
import com.pocketmedia.tool.model.*
import org.junit.Assert.*
import org.junit.Test

class AudioLimitTest {
    private val meeting = MediaInfo(durationMs = 10800000, channels = 2, sampleRate = 48000)
    private val config = AudioTaskConfig(mode = AudioMode.TARGET_SIZE, targetSizeBytes = 20 * AUDIO_MB)

    @Test
    fun threeHourAacReservesIndexAndAdaptsSpeech() {
        val plan = planAudio(config, meeting)
        assertTrue(plan.feasible)
        assertEquals(1, plan.channels)
        assertEquals(16000, plan.rate)
        assertEquals(13800, plan.bps)
        assertTrue(plan.overheadBytes > 670000)
        assertTrue(plan.estimatedBytes in 19000000L..20000000L)
        assertEquals("20 MB", audioSize(plan.limit))
        val stereo = planAudio(config.copy(channels = 2), meeting)
        assertFalse(stereo.feasible)
        assertEquals(2, stereo.channels)
        assertFalse(planAudio(config.copy(sampleRate = 48000), meeting).feasible)
        assertFalse(planAudio(config.copy(targetSizeBytes = 5 * AUDIO_MB), meeting).feasible)
    }

    @Test
    fun discreteMp3RatesAndOpusFrames() {
        val mp3 = config.copy(outputFormat = AudioOutputFormat.MP3)
        val first = planAudio(mp3, meeting)
        assertFalse(first.feasible)
        assertEquals(16000, first.minimumBps)
        val at50 = planAudio(mp3.copy(targetSizeBytes = 50 * AUDIO_MB), meeting)
        assertEquals(32000, at50.bps)
        assertEquals(24000, at50.lowerBitrate(at50.bps, 51000000))
        assertNull(at50.lowerBitrate(at50.bps, at50.limit))
        val opus = planAudio(config.copy(outputFormat = AudioOutputFormat.OPUS), meeting)
        assertTrue(opus.feasible)
        assertEquals(0, opus.bps % 400)
    }

    @Test
    fun retryOnlyReducesBitrateAndNeverPredictionsAboveLimit() {
        for (format in AudioOutputFormat.entries.filterNot { it.isLossless }) {
            for (duration in listOf(500L, 120000L, 3600000L, 10800000L, 86400000L)) {
                for (limit in listOf(AUDIO_MIN, 100000L, AUDIO_MB, 20 * AUDIO_MB, 50 * AUDIO_MB,
                        70 * AUDIO_MB, 100 * AUDIO_MB, AUDIO_MAX)) {
                    val plan = planAudio(
                        config.copy(outputFormat = format, targetSizeBytes = limit),
                        meeting.copy(durationMs = duration)
                    )
                    if (plan.feasible) {
                        assertTrue(plan.estimatedBytes <= limit)
                        assertTrue(plan.bps >= plan.minimumBps)
                        val next = plan.lowerBitrate(plan.bps, limit + 1)
                        assertTrue(next == null || next in plan.minimumBps until plan.bps)
                    } else assertTrue(plan.minimumBytes > limit)
                }
            }
        }
    }

    @Test
    fun increasingTheLimitNeverBlocksAnAutomaticPlan() {
        for (format in AudioOutputFormat.entries.filterNot { it.isLossless }) {
            for (channels in listOf(1, 2)) {
                val input = meeting.copy(channels = channels)
                var previouslyFeasible = false
                for (mb in 1..110) {
                    val plan = planAudio(config.copy(
                        outputFormat = format, targetSizeBytes = mb * AUDIO_MB
                    ), input)
                    if (previouslyFeasible) assertTrue("$format $mb MB", plan.feasible)
                    if (!plan.feasible) {
                        val suggested = roundAudioLimitUp(plan.minimumBytes)
                        assertTrue(planAudio(config.copy(
                            outputFormat = format, targetSizeBytes = suggested
                        ), input).feasible)
                    }
                    previouslyFeasible = plan.feasible
                }
            }
        }
    }

    @Test
    fun noLosslessOrMissingDurationEstimates() {
        assertThrows(IllegalArgumentException::class.java) {
            planAudio(config, MediaInfo())
        }
        assertThrows(IllegalArgumentException::class.java) {
            planAudio(config.copy(outputFormat = AudioOutputFormat.FLAC), meeting)
        }
    }
}
