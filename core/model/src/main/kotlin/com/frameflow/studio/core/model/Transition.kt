package com.frameflow.studio.core.model

import kotlinx.serialization.Serializable

/** How one main clip gives way to the next (section 9 of the Phase 4 design). */
@Serializable
enum class TransitionKind {
    DISSOLVE,
    DIP_BLACK,
    DIP_WHITE,
    SLIDE_LEFT,
    SLIDE_RIGHT,
    SLIDE_UP,
    SLIDE_DOWN,
    PUSH_LEFT,
    PUSH_RIGHT,
    PUSH_UP,
    PUSH_DOWN,
    ZOOM_IN,
    ZOOM_OUT,
    SPIN,
    WIPE_LEFT,
    WIPE_RIGHT,
    WIPE_UP,
    WIPE_DOWN,
    CIRCLE,
    BLUR,
    GLITCH,
}

/**
 * The transition into a main clip from the clip before it. The two clips overlap by [durationUs],
 * so each transition makes the project that much shorter while the clips keep their own lengths.
 */
@Serializable
data class Transition(val kind: TransitionKind, val durationUs: Long = DEFAULT_US) {
    val isValid: Boolean get() = durationUs in MIN_US..MAX_US

    companion object {
        const val MIN_US: Long = 100_000
        const val MAX_US: Long = 2_000_000
        const val DEFAULT_US: Long = 500_000
    }
}
