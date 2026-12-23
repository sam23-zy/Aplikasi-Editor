package com.frameflow.studio.core.model

import kotlinx.serialization.Serializable

/** How the motion between a keyframe and the next one runs. */
@Serializable
enum class Easing { SMOOTH, LINEAR }

/**
 * A placement an item reaches at [atUs]. Times are content time: the source position for video,
 * and the time since the item's start for photos and titles. [easing] shapes the motion from
 * this keyframe to the next.
 */
@Serializable
data class Keyframe(
    val atUs: Long,
    val placement: LayerPlacement,
    val easing: Easing = Easing.SMOOTH,
)

/** Keyframes an item may hold. */
const val MAX_KEYFRAMES = 50

/** At most [MAX_KEYFRAMES]; times at least 0 and strictly increasing; every placement valid. */
val List<Keyframe>.areValidKeyframes: Boolean
    get() = size <= MAX_KEYFRAMES &&
        all { it.atUs >= 0 && it.placement.isValid } &&
        zipWithNext().all { (a, b) -> a.atUs < b.atUs }

/** The eased fraction for [t] in 0..1: SMOOTH is t²(3 − 2t); LINEAR is t. */
fun Easing.ease(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return when (this) {
        Easing.SMOOTH -> x * x * (3f - 2f * x)
        Easing.LINEAR -> x
    }
}

/**
 * The placement at content time [atUs]: [base] when there are no keyframes; the first one's
 * before it and the last one's after it; between two, each value (centre, scale, turn, opacity)
 * goes linearly by the eased fraction, eased by the earlier keyframe's easing.
 */
fun List<Keyframe>.placementAt(atUs: Long, base: LayerPlacement): LayerPlacement {
    if (isEmpty()) return base
    val found = binarySearchBy(atUs) { it.atUs }
    if (found >= 0) return this[found].placement
    val next = -found - 1
    if (next == 0) return first().placement
    if (next == size) return last().placement
    val from = this[next - 1]
    val to = this[next]
    val t = from.easing.ease(((atUs - from.atUs).toDouble() / (to.atUs - from.atUs)).toFloat())
    val a = from.placement
    val b = to.placement
    return LayerPlacement(
        centerX = lerp(a.centerX, b.centerX, t),
        centerY = lerp(a.centerY, b.centerY, t),
        scale = lerp(a.scale, b.scale, t),
        rotationDegrees = lerp(a.rotationDegrees, b.rotationDegrees, t),
        opacity = lerp(a.opacity, b.opacity, t),
    )
}

private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

/**
 * [this] cut at content [atUs]. The first part keeps the keyframes before the cut, the second
 * those after it, with its times moved by [secondShiftUs]. A part whose other side has keyframes
 * also gets one at the cut, with the placement there and the easing of the move it cuts, so
 * neither part's motion jumps. A keyframe exactly at the cut goes to both parts.
 */
internal fun List<Keyframe>.splitAt(atUs: Long, base: LayerPlacement, secondShiftUs: Long): Pair<List<Keyframe>, List<Keyframe>> {
    if (isEmpty()) return this to this
    val before = filter { it.atUs <= atUs }
    val after = filter { it.atUs >= atUs }
    val onCut = before.lastOrNull()?.takeIf { it.atUs == atUs }
    val cut = onCut ?: Keyframe(atUs, placementAt(atUs, base), before.lastOrNull()?.easing ?: Easing.SMOOTH)
    val first = if (after.isNotEmpty() && onCut == null) before + cut else before
    val second = if (before.isNotEmpty() && onCut == null) listOf(cut) + after else after
    return first to second.map { it.copy(atUs = it.atUs + secondShiftUs) }
}

/**
 * The keyframes of a photo or title whose start moved by [deltaUs] (positive: later). Each keeps
 * its moment on the timeline; motion trimmed away leaves a keyframe at the new start.
 */
internal fun List<Keyframe>.startMovedBy(deltaUs: Long, base: LayerPlacement): List<Keyframe> = when {
    isEmpty() || deltaUs == 0L -> this
    deltaUs > 0 -> splitAt(deltaUs, base, -deltaUs).second
    else -> map { it.copy(atUs = it.atUs - deltaUs) }
}

/**
 * [this] played backwards: the motion over content [fromUs]..[toUs] (cut at both edges), each
 * keyframe moved to `pivotUs − atUs`, in order. Each move keeps its easing, which moves to the
 * keyframe that now starts it; the last keeps the first move's old end easing, so mirroring
 * twice gives the keyframes back.
 */
internal fun List<Keyframe>.mirrored(fromUs: Long, toUs: Long, pivotUs: Long, base: LayerPlacement): List<Keyframe> {
    if (isEmpty()) return this
    val inside = splitAt(fromUs, base, 0).second.let { it.splitAt(toUs, it.placementAt(toUs, base), 0).first }
    return inside.indices.reversed().map { k ->
        val easing = if (k > 0) inside[k - 1].easing else inside.last().easing
        inside[k].copy(atUs = pivotUs - inside[k].atUs, easing = easing)
    }
}
