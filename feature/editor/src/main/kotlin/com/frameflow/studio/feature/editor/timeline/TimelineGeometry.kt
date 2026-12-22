package com.frameflow.studio.feature.editor.timeline

import com.frameflow.studio.core.model.Clip
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToLong

/*
 * Pure layout maths for the timeline. Times are microseconds, distances are pixels. Positions
 * are computed in Double and only narrowed at the end, so hours of media keep their precision.
 */

/** How many pixels one second of the timeline takes. */
internal data class TimelineScale(val pxPerSecond: Float) {

    fun toPx(us: Long): Float = (us.toDouble() * pxPerSecond / US_PER_SECOND).toFloat()

    fun toUs(px: Float): Long = (px.toDouble() / pxPerSecond * US_PER_SECOND).roundToLong()

    fun zoomedBy(factor: Float): TimelineScale = TimelineScale((pxPerSecond * factor).coerceIn(MIN_PX_PER_SECOND, MAX_PX_PER_SECOND))

    companion object {
        const val MIN_PX_PER_SECOND = 8f
        const val MAX_PX_PER_SECOND = 2_000f
        const val DEFAULT_PX_PER_SECOND = 100f

        /** Share of the width the whole project takes when the timeline is fitted to it. */
        private const val FIT_FRACTION = 0.8

        /** A scale that shows [durationUs] in 80% of [widthPx]; the default for an empty project. */
        fun fitting(durationUs: Long, widthPx: Float): TimelineScale {
            if (durationUs <= 0 || widthPx <= 0f) return TimelineScale(DEFAULT_PX_PER_SECOND)
            val pxPerSecond = widthPx * FIT_FRACTION / (durationUs.toDouble() / US_PER_SECOND)
            return TimelineScale(pxPerSecond.toFloat().coerceIn(MIN_PX_PER_SECOND, MAX_PX_PER_SECOND))
        }
    }
}

/** [timeUs], pulled onto the playhead when it is within [thresholdPx] of it on screen. */
internal fun snapToPlayhead(timeUs: Long, playheadUs: Long, scale: TimelineScale, thresholdPx: Float): Long =
    if (abs(scale.toPx(timeUs - playheadUs)) <= thresholdPx) playheadUs else timeUs

/**
 * Where the clip at [draggedIndex] lands when its centre is dragged to [dragCentreUs]: after
 * every other clip whose middle it has passed.
 */
internal fun dropIndex(clips: List<Clip>, draggedIndex: Int, dragCentreUs: Long): Int =
    clips.withIndex().count { (index, clip) -> index != draggedIndex && clip.startUs + clip.durationUs / 2 < dragCentreUs }

private val RULER_STEPS_US = longArrayOf(
    100_000, 200_000, 500_000, 1_000_000, 2_000_000, 5_000_000, 10_000_000, 15_000_000,
    30_000_000, 60_000_000, 120_000_000, 300_000_000, 600_000_000,
)

/** The finest ruler step whose marks are at least [minSpacingPx] apart (ten minutes at most). */
internal fun rulerStepUs(scale: TimelineScale, minSpacingPx: Float): Long =
    RULER_STEPS_US.firstOrNull { scale.toPx(it) >= minSpacingPx } ?: RULER_STEPS_US.last()

/** One picture of a clip's filmstrip, placed from the clip's left edge. */
internal data class FrameTile(val index: Int, val startPx: Float, val widthPx: Float, val sourceTimeUs: Long)

/** Frame times are rounded to this, so small zoom changes reuse frames already loaded. */
private const val FRAME_STEP_US = 100_000L

/**
 * The filmstrip tiles of [clip] that show between [visibleFromPx] and [visibleToPx], measured
 * from the clip's left edge. Only those are made, however long the clip, so the timeline asks for
 * no more frames than fit on screen. Each tile shows the media at its middle, floored to 100 ms,
 * following the clip's speed and trim.
 */
internal fun filmstripTiles(
    clip: Clip,
    scale: TimelineScale,
    tileWidthPx: Float,
    visibleFromPx: Float,
    visibleToPx: Float,
): List<FrameTile> {
    val clipWidthPx = scale.toPx(clip.durationUs)
    if (tileWidthPx <= 0f || clipWidthPx <= 0f) return emptyList()
    val fromPx = visibleFromPx.coerceAtLeast(0f)
    val toPx = visibleToPx.coerceAtMost(clipWidthPx)
    if (toPx <= fromPx) return emptyList()
    val first = floor(fromPx / tileWidthPx).toInt()
    val last = ceil(toPx / tileWidthPx).toInt() - 1
    val lastSourceUs = (clip.sourceEndUs - 1).coerceAtLeast(clip.sourceStartUs)
    return (first..last).map { index ->
        val startPx = index * tileWidthPx
        val widthPx = minOf(tileWidthPx, clipWidthPx - startPx)
        val middleUs = scale.toUs(startPx + widthPx / 2) / FRAME_STEP_US * FRAME_STEP_US
        val sourceUs = clip.sourceStartUs + (middleUs * clip.speed.toDouble()).toLong()
        FrameTile(index, startPx, widthPx, sourceUs.coerceIn(clip.sourceStartUs, lastSourceUs))
    }
}

private const val US_PER_SECOND = 1_000_000.0
