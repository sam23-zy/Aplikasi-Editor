package com.frameflow.studio.core.media.render

import com.frameflow.studio.core.model.CaptionStyle
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.TextClip
import com.frameflow.studio.core.model.TransitionKind

/**
 * What a project renders, the same for preview and export: [layers] of picture from the top one
 * down (overlay tracks, then the transition layer, then the main track), [audio] lanes of sound beside the main track's own, and [texts] from the bottom one up,
 * captions last. Every layer and audio lane covers 0 until [lengthUs] with pieces and gaps.
 */
data class RenderPlan(
    val lengthUs: Long,
    val layers: List<VideoLayer>,
    val audio: List<AudioLane>,
    val texts: List<TextLane>,
) {
    /** More than one layer of picture, so the layers are stacked by a compositor. */
    val isLayered: Boolean get() = layers.size > 1

    /** Whether anything plays sound. */
    val hasSound: Boolean
        get() = (layers.asSequence().flatMap { it.pieces } + audio.asSequence().flatMap { it.pieces }).any { it is MediaPiece && it.audible }

    /** Nothing to show: no piece of the main layer has media. */
    val isEmpty: Boolean get() = layers.none { layer -> layer.role == LayerRole.MAIN && layer.pieces.any { it is MediaPiece } }
}

/**
 * What a layer of picture holds: an overlay track's clips, top layer first, sit above the heads of
 * main clips entering by a transition, which sit above the main track.
 */
enum class LayerRole { OVERLAY, TRANSITION, MAIN }

/** A layer of picture; an OVERLAY layer is the overlay track [trackId]. */
data class VideoLayer(val role: LayerRole, val pieces: List<Piece>, val trackId: String? = null)

/** A stretch of a layer or lane, in timeline time. */
sealed interface Piece {
    val startUs: Long
    val durationUs: Long
}

val Piece.endUs: Long get() = startUs + durationUs

/** Nothing: no picture on its layer, no sound on its lane. */
data class GapPiece(override val startUs: Long, override val durationUs: Long) : Piece

/**
 * Part of [clip], playing [sourceStartUs] until [sourceEndUs] of [asset] (for a photo, 0 until
 * [durationUs]). [motion] is the transition it takes part in; [gain] its fades, relative to the
 * piece; [audible] whether it plays sound.
 */
data class MediaPiece(
    override val startUs: Long,
    override val durationUs: Long,
    val clip: Clip,
    val asset: MediaAsset,
    val sourceStartUs: Long,
    val sourceEndUs: Long,
    val motion: TransitionWindow?,
    val gain: List<GainRamp>,
    val audible: Boolean,
) : Piece

/** A transition from [startUs] for [durationUs] of timeline; [incoming] for the clip it brings in. */
data class TransitionWindow(val kind: TransitionKind, val startUs: Long, val durationUs: Long, val incoming: Boolean)

/** Sound rising from silence, or falling to it, over [durationUs] from [startUs] relative to its piece (possibly before it). */
data class GainRamp(val startUs: Long, val durationUs: Long, val rising: Boolean)

data class AudioLane(val trackId: String, val pieces: List<Piece>)

/** Titles of one TEXT track, or the cues of the CAPTIONS track drawn in [captions]. */
data class TextLane(val trackId: String, val items: List<TextClip>, val captions: CaptionStyle?)
