package com.frameflow.studio.core.autoedit.analysis

/** The look of a video's frame by its index, or null when it cannot be read. */
fun interface FrameProbe {
    fun at(frameIndex: Long): FrameMetrics?
}

/**
 * Frame-accurate scene cuts (design §8). A coarse series of frames is searched for intervals whose
 * distance passes the shot-boundary test; each is then bisected on frame indices until two
 * neighbouring frames remain. A real cut is a jump between them, kept when their distance is at
 * least 0.6 of the interval's; a change spread over many frames, such as a pan or a fade, is not.
 */
object SceneCuts {
    const val COARSE_EVERY_US = 500_000L
    private const val KEEP_SHARE = 0.6f
    private const val MICROS = 1_000_000.0

    /** The coarse sample times in [fromUs]..[toUs]: the key frames there, and one every 0.5 s from [fromUs]. */
    fun coarseTimes(fromUs: Long, toUs: Long, keyFramesUs: List<Long>): List<Long> {
        if (toUs <= fromUs) return emptyList()
        val times = sortedSetOf<Long>()
        keyFramesUs.filterTo(times) { it in fromUs until toUs }
        var atUs = fromUs
        while (atUs < toUs) {
            times += atUs
            atUs += COARSE_EVERY_US
        }
        return times.toList()
    }

    /**
     * The cuts in [series], in order: each the time of the first frame of a new shot, in a video
     * of [fps] frames a second whose frames [probe] reads. [onProgress] hears the share of
     * candidates done; when [isActive] turns false the search stops with the cuts found so far.
     */
    fun find(
        series: List<TimedFrame>,
        fps: Double,
        probe: FrameProbe,
        onProgress: (Float) -> Unit,
        isActive: () -> Boolean,
    ): List<Long> {
        val sorted = series.sortedBy { it.atUs }
        val distances = sorted.zipWithNext { a, b -> FrameMeasure.distance(a.metrics, b.metrics) }
        val threshold = ShotBoundaries.threshold(distances)
        val candidates = distances.indices.filter { distances[it] > threshold }
        val cuts = sortedSetOf<Long>()
        if (candidates.isEmpty()) onProgress(1f)
        candidates.forEachIndexed { done, i ->
            if (!isActive()) return cuts.toList()
            refine(sorted[i], sorted[i + 1], distances[i], fps, probe, isActive)?.let { cuts += it }
            onProgress((done + 1f) / candidates.size)
        }
        return cuts.toList()
    }

    /** The index of the frame shown at [atUs]. */
    fun frameOf(atUs: Long, fps: Double): Long = Math.round(atUs * fps / MICROS)

    /** When frame [frameIndex] is shown. */
    fun timeOf(frameIndex: Long, fps: Double): Long = Math.round(frameIndex * MICROS / fps)

    private fun refine(a: TimedFrame, b: TimedFrame, distance: Float, fps: Double, probe: FrameProbe, isActive: () -> Boolean): Long? {
        var low = frameOf(a.atUs, fps)
        var high = frameOf(b.atUs, fps)
        if (high <= low) return null
        var lowLook = a.metrics
        var highLook = b.metrics
        while (high - low > 1) {
            if (!isActive()) return null
            val middle = (low + high) / 2
            val middleLook = probe.at(middle) ?: return null
            // Follow the half that changes more.
            if (FrameMeasure.distance(lowLook, middleLook) >= FrameMeasure.distance(middleLook, highLook)) {
                high = middle
                highLook = middleLook
            } else {
                low = middle
                lowLook = middleLook
            }
        }
        return if (FrameMeasure.distance(lowLook, highLook) >= KEEP_SHARE * distance) timeOf(high, fps) else null
    }
}
