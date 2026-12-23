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
