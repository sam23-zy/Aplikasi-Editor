package com.frameflow.studio.core.autoedit.analysis

import kotlinx.serialization.Serializable

/** A sampled frame of a video (or a photo's one frame) at [atUs], with its [motion] against the frame 120 ms later. */
@Serializable
data class AnalysisSample(val atUs: Long, val metrics: FrameMetrics, val motion: Float)

/**
 * What Auto Edit knows about one video or photo: its sampled frames, where its shots change, and
 * how loud its sound is in each 250 ms window from the start ([loudnessDb], in dBFS; empty for a
 * photo or a video without sound). Kept on disk, so [version] changes when the measures do.
 */
@Serializable
data class MediaAnalysis(
    val version: Int = VERSION,
    val durationUs: Long,
    val frameRate: Float? = null,
    val samples: List<AnalysisSample>,
    val boundariesUs: List<Long> = emptyList(),
    val loudnessDb: List<Float> = emptyList(),
) {
    /** The loudness of the window around [atUs] (the last one past the end), or null without sound. */
    fun loudnessAt(atUs: Long): Float? {
        if (loudnessDb.isEmpty()) return null
        val index = (atUs.coerceAtLeast(0) / LOUDNESS_WINDOW_US).coerceAtMost(loudnessDb.lastIndex.toLong()).toInt()
        return loudnessDb[index]
    }

    companion object {
        const val VERSION = 1
        const val LOUDNESS_WINDOW_US = 250_000L
    }
}
