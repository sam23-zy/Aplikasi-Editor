package com.frameflow.studio.core.model

/**
 * How smart crop frames main clip [clipId]: its [placement] and the [keyframes] that follow the
 * faces through it (empty for a still framing). [followedFaces] is false when no face was found
 * and the clip is simply centred.
 */
data class ClipFraming(
    val clipId: String,
    val placement: LayerPlacement,
    val keyframes: List<Keyframe>,
    val followedFaces: Boolean,
)
