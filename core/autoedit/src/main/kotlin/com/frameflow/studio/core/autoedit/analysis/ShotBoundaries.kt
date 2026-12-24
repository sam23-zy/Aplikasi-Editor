package com.frameflow.studio.core.autoedit.analysis

import kotlin.math.max

/**
 * Where a video's shots change. The frames are its sampled key frames and their partners, in time
 * order; between two neighbours the [FrameMeasure.distance] must pass [threshold], and the
 * boundary is placed midway between them.
 */
object ShotBoundaries {
    const val MIN_DISTANCE = 0.30f
    private const val MEDIAN_FACTOR = 3f

    fun find(frames: List<TimedFrame>): List<Long> {
        if (frames.size < 2) return emptyList()
        val sorted = frames.sortedBy { it.atUs }
        val distances = sorted.zipWithNext { a, b -> FrameMeasure.distance(a.metrics, b.metrics) }
        val threshold = threshold(distances)
        return distances.indices
            .filter { distances[it] > threshold }
            .map { (sorted[it].atUs + sorted[it + 1].atUs) / 2 }
    }

    /** A boundary's distance must be more than this: [MIN_DISTANCE], or three times the median of [distances]. */
    fun threshold(distances: List<Float>): Float = max(MIN_DISTANCE, MEDIAN_FACTOR * median(distances))

    private fun median(values: List<Float>): Float {
        if (values.isEmpty()) return 0f
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[middle] else (sorted[middle - 1] + sorted[middle]) / 2f
    }
}
