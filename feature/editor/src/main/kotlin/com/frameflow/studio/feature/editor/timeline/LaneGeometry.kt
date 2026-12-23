package com.frameflow.studio.feature.editor.timeline

import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.feature.editor.LaneItemUi
import com.frameflow.studio.feature.editor.LaneUi

/*
 * Pure layout maths for the timeline's lanes. Heights are in dp; times are microseconds.
 */

/** Height of the main lane, which shows the clips' frames. */
internal const val MAIN_LANE_DP = 56f

/** Height of every other lane. */
internal const val LANE_DP = 36f

/** Space between two lanes. */
internal const val LANE_GAP_DP = 4f

/** Width of the strip at the left edge that mutes or hides each lane. */
internal const val GUTTER_DP = 28f

/** How tall a lane of [kind] is drawn, in dp. */
internal fun laneHeight(kind: TrackKind): Float = if (kind == TrackKind.MAIN) MAIN_LANE_DP else LANE_DP

/** Where each of [lanes] starts, in dp from the top of the first, in the order given. */
internal fun laneTops(lanes: List<LaneUi>): List<Float> {
    var top = 0f
    return lanes.map { lane -> top.also { top += laneHeight(lane.kind) + LANE_GAP_DP } }
}

/** How tall [lanes] are together, in dp, from the top of the first to the bottom of the last. */
internal fun lanesHeight(lanes: List<LaneUi>): Float =
    if (lanes.isEmpty()) 0f else lanes.sumOf { laneHeight(it.kind).toDouble() }.toFloat() + LANE_GAP_DP * (lanes.size - 1)

/**
 * Where each main clip is drawn: from the middle of the transition into it to the middle of the
 * one out of it, so clips that overlap in a transition sit back to back on the lane.
 */
internal fun mainClipSpans(clips: List<Clip>): List<LongRange> {
    fun boundaryUs(index: Int): Long {
        val clip = clips[index]
        return if (index == 0) clip.startUs else clip.startUs + (clip.transitionIn?.durationUs ?: 0L) / 2
    }
    return clips.indices.map { index ->
        val startUs = boundaryUs(index)
        val endUs = if (index + 1 < clips.size) boundaryUs(index + 1) else clips[index].endUs
        startUs until endUs.coerceAtLeast(startUs)
    }
}

/**
 * The indices of the items that reach into [fromUs]..[toUs]. The items of a lane are sorted and
 * never overlap, so a lane of thousands of captions is searched, not walked.
 */
internal fun List<LaneItemUi>.indicesBetween(fromUs: Long, toUs: Long): IntRange {
    var low = 0
    var high = size
    while (low < high) {
        val mid = (low + high) ushr 1
        if (this[mid].endUs <= fromUs) low = mid + 1 else high = mid
    }
    var end = low
    while (end < size && this[end].startUs <= toUs) end++
    return low until end
}

/** The item playing at [timeUs] on a lane, if any. */
internal fun List<LaneItemUi>.itemAt(timeUs: Long): LaneItemUi? =
    indicesBetween(timeUs, timeUs).firstOrNull { timeUs >= this[it].startUs && timeUs < this[it].endUs }?.let(::get)
