package com.pocketmedia.tool.ui

import com.pocketmedia.tool.engine.*
import com.pocketmedia.tool.model.*

internal fun initialAudioLimit(files: List<SelectedFile>, info: MediaInfo?): Long {
    val source = files.map { it.sizeBytes }.filter { it > 0 }.minOrNull()
    val half = source?.div(2) ?: (5 * AUDIO_MB)
    val step = when {
        half >= 100 * AUDIO_MB -> 25 * AUDIO_MB
        half >= 10 * AUDIO_MB -> 5 * AUDIO_MB
        half >= AUDIO_MB -> AUDIO_MB / 2
        else -> 1000L
    }
    val goal = (half / step * step).coerceIn(AUDIO_MIN, AUDIO_MAX)
    if (info == null || info.durationMs <= 0) return goal
    val plan = planAudio(AudioTaskConfig(targetSizeBytes = goal), info)
    return if (plan.feasible) goal else roundAudioLimitUp(plan.minimumBytes)
}

internal data class AudioPreflight(
    val plans: List<AudioPlan>,
    val pending: Boolean,
    val unknown: Int,
) {
    val blocked = plans.any { !it.feasible }
    val suggested = plans.filterNot { it.feasible }.maxOfOrNull { it.minimumBytes }
        ?.let(::roundAudioLimitUp)
}

internal fun Draft.audioPreflight(): AudioPreflight? {
    if (operation != Operation.AUDIO_COMPRESS) return null
    val metadata = files.mapIndexed { index, file ->
        audioMetadata[file] ?: info.takeIf { index == 0 }
    }
    val ready = metadata.filterNotNull().filter { it.durationMs > 0 }
    return AudioPreflight(
        ready.map { planAudio(audio, it) },
        pending = metadata.any { it == null },
        unknown = metadata.size - ready.size,
    )
}
