package com.frameflow.studio.core.autoedit.analysis

import kotlinx.serialization.Serializable

/**
 * What one frame looks like, measured from its pixels; every value is on a 0..1 scale except
 * [sharpness], which grows with detail.
 *
 * - [meanLuma] and [contrast]: the mean and spread of luma (BT.601).
 * - [sharpness]: the variance of the luma Laplacian over the mean luma plus 0.05.
 * - [colourfulness]: Hasler and Süsstrunk's measure.
 * - [clipped]: the share of pixels darker than 0.02 or brighter than 0.98.
 * - [lumaHistogram]: 16 bins that sum to 1.
 * - [hueHistogram]: 12 bins of 30°, each pixel weighted by its saturation; they sum to 1, or are
 *   all zero for a frame without colour.
 */
@Serializable
data class FrameMetrics(
    val meanLuma: Float,
    val contrast: Float,
    val sharpness: Float,
    val colourfulness: Float,
    val clipped: Float,
    val lumaHistogram: List<Float>,
    val hueHistogram: List<Float>,
)

/** A frame's [metrics] at [atUs] in its video. */
data class TimedFrame(val atUs: Long, val metrics: FrameMetrics)
