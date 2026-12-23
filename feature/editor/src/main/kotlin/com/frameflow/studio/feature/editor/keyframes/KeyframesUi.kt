package com.frameflow.studio.feature.editor.keyframes

import androidx.compose.runtime.Immutable
import com.frameflow.studio.core.model.Easing

/** The selected item's keyframes, while the playhead is inside it. */
@Immutable
data class KeyframesUi(
    val itemId: String,
    /** Timeline times of its keyframes inside it. */
    val timesUs: List<Long>,
    /** The easing of the keyframe at the playhead, or null when there is none. */
    val atPlayhead: Easing?,
    /** False at MAX_KEYFRAMES, unless one is at the playhead. */
    val canToggle: Boolean,
)
