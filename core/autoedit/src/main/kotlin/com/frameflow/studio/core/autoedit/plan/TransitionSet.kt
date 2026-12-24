package com.frameflow.studio.core.autoedit.plan

import com.frameflow.studio.core.model.TransitionKind
import kotlinx.serialization.Serializable

/** The Transitions row: the style's own kinds, none, or one of three fixed sets (design §6.2). */
@Serializable
enum class TransitionSet {
    STYLE,
    CUTS_ONLY,
    SMOOTH,
    DYNAMIC,
    GLITCH,
    ;

    fun kinds(style: AutoEditStyle): List<TransitionKind> = when (this) {
        STYLE -> style.palette
        CUTS_ONLY -> emptyList()
        SMOOTH -> listOf(TransitionKind.DISSOLVE, TransitionKind.DIP_BLACK, TransitionKind.DIP_WHITE, TransitionKind.BLUR)
        DYNAMIC -> listOf(
            TransitionKind.PUSH_LEFT, TransitionKind.PUSH_RIGHT, TransitionKind.PUSH_UP, TransitionKind.PUSH_DOWN,
            TransitionKind.SLIDE_LEFT, TransitionKind.SLIDE_RIGHT, TransitionKind.SLIDE_UP, TransitionKind.SLIDE_DOWN,
            TransitionKind.ZOOM_IN, TransitionKind.ZOOM_OUT, TransitionKind.SPIN,
        )
        GLITCH -> listOf(
            TransitionKind.GLITCH, TransitionKind.ZOOM_IN, TransitionKind.WIPE_LEFT,
            TransitionKind.WIPE_RIGHT, TransitionKind.WIPE_UP, TransitionKind.WIPE_DOWN,
        )
    }
}
