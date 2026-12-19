package com.pocketmedia.tool.engine

import com.pocketmedia.tool.model.*
import kotlin.math.ceil

/** End-exclusive intervals. Never report success while discarding the tail. */
internal fun computeSegments(
    info: MediaInfo,
    mode: SplitMode,
    startMs: Long,
    endMs: Long,
    segmentDurationSec: Int,
    segmentCount: Int,
    segmentMaxSizeBytes: Long,
    totalFileBytes: Long,
): List<Pair<Long, Long>> {
    val duration = info.durationMs
    require(duration >= 100) { "无法读取时长，或文件短于 0.1 秒" }
    return when (mode) {
        SplitMode.RANGE -> {
            require(
                startMs >= 0 &&
                    startMs < duration &&
                    endMs > startMs &&
                    endMs <= duration &&
                    endMs - startMs >= 100
            ) {
                "请在文件时长内选取至少 0.1 秒的片段"
            }
            listOf(startMs to endMs)
        }
        SplitMode.BY_COUNT -> {
            require(segmentCount in 2..50 && duration / segmentCount >= 100) { "请减少分段数量" }
            List(segmentCount) {
                duration * it / segmentCount to duration * (it + 1) / segmentCount
            }
        }
        else -> {
            val interval =
                if (mode == SplitMode.BY_DURATION) {
                    require(segmentDurationSec > 0)
                    segmentDurationSec * 1000L
                } else {
                    require(totalFileBytes > 0 && segmentMaxSizeBytes > 0)
                    (duration * (segmentMaxSizeBytes * 0.9) / totalFileBytes)
                        .toLong()
                        .coerceAtLeast(100)
                }
            val count = ceil(duration.toDouble() / interval).toInt()
            require(count in 1..500) { "预计超过 500 段，请增大每段时长或大小" }
            val ranges =
                MutableList(count) { i -> i * interval to minOf(duration, (i + 1) * interval) }
            // A few frames alone might produce an empty container. Keep them in the previous clip.
            if (count > 1 && duration - ranges.last().first < 100) {
                ranges.removeAt(count - 1)
                ranges[ranges.lastIndex] = ranges.last().first to duration
            }
            ranges
        }
    }
}

internal fun imageRanges(width: Int, height: Int, config: ImageTaskConfig): List<IntRange> {
    if (config.sliceMode == ImageSliceMode.BY_COUNT) {
        val n = config.sliceCount
        require(n in 2..50 && n <= height) { "分片数量不适合此图，请减少张数" }
        return List(n) { height * it / n until height * (it + 1) / n }
    }
    val step =
        if (config.sliceMode == ImageSliceMode.BY_HEIGHT) config.sliceHeightPx
        else (width.toLong() * config.sliceAspectHeight / config.sliceAspectWidth).toInt()
    require(step > 0 && (height - 1) / step < 500) { "切片过多，请增大每片高度" }
    return (0 until height step step).map { it until minOf(height, it + step) }
}
