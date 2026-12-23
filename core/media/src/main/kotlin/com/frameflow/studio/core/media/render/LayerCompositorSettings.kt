package com.frameflow.studio.core.media.render

import androidx.annotation.OptIn
import androidx.media3.common.OverlaySettings
import androidx.media3.common.VideoCompositorSettings
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.StaticOverlaySettings
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.placementAt

/**
 * One input of a layered composition: [layer], or only its media of [kind] when that is set. The
 * preview plays a layer's videos and its photos as two inputs (see `PreviewFiller`).
 */
data class LayerInput(val layer: VideoLayer, val kind: MediaKind? = null)

/**
 * How Media3's compositor stacks a layered composition: input 0 is the clock, which is never
 * seen, and input i is [inputs] [i − 1], the top layer first. The output is always the frame,
 * never the size of the clock. An input is hidden where its layer has a gap or media of another
 * kind, so the black placeholder of a gap, or the filler, never covers the layers beneath; an
 * overlay clip is drawn at its opacity at the frame's time (its matrix has already placed it); a
 * piece taking part in a transition gets the transition's opacity, move, scale and turn at the
 * frame's time; anything else is drawn as it is.
 */
@OptIn(UnstableApi::class)
class LayerCompositorSettings(
    private val inputs: List<LayerInput>,
    private val width: Int,
    private val height: Int,
) : VideoCompositorSettings {

    override fun getOutputSize(inputSizes: List<Size>): Size = Size(width, height)

    override fun getOverlaySettings(inputId: Int, presentationTimeUs: Long): OverlaySettings {
        val input = inputs.getOrNull(inputId - 1) ?: return HIDDEN
        val piece = input.layer.pieceAt(presentationTimeUs) as? MediaPiece ?: return HIDDEN
        if (input.kind != null && piece.asset.kind != input.kind) return HIDDEN
        if (input.layer.role == LayerRole.OVERLAY) return faded(piece.clip.placementAt(presentationTimeUs, piece.asset.kind).opacity)
        val window = piece.motion ?: return SHOWN
        return placed(TransitionMotion.look(window, presentationTimeUs))
    }

    private companion object {
        val HIDDEN: OverlaySettings = StaticOverlaySettings.Builder().setAlphaScale(0f).build()
        val SHOWN: OverlaySettings = StaticOverlaySettings.Builder().build()

        /** Drawn as it is, at [alpha]. */
        fun faded(alpha: Float): OverlaySettings =
            if (alpha >= 1f) SHOWN else StaticOverlaySettings.Builder().setAlphaScale(alpha.coerceIn(0f, 1f)).build()

        /**
         * [look] as overlay settings. A move is in NDC, two units across the frame, and Media3
         * keeps each anchor within ±1: the frame's anchor goes as far as it can, and the layer's
         * own anchor, which Media3 subtracts times the scale, carries the rest.
         */
        fun placed(look: LayerLook): OverlaySettings {
            val (backgroundX, overlayX) = anchors(2f * look.offsetX, look.scale)
            val (backgroundY, overlayY) = anchors(0f - 2f * look.offsetY, look.scale)
            return StaticOverlaySettings.Builder()
                .setAlphaScale(look.alpha.coerceAtLeast(0f))
                .setScale(look.scale, look.scale)
                // Media3 turns counter-clockwise; a look turns clockwise.
                .setRotationDegrees(0f - look.rotationDegrees)
                .setBackgroundFrameAnchor(backgroundX, backgroundY)
                .setOverlayFrameAnchor(overlayX, overlayY)
                .build()
        }

        /** The frame's and the layer's anchor for a move of [moveNdc]: the move is background − scale × overlay. */
        fun anchors(moveNdc: Float, scale: Float): Pair<Float, Float> {
            val background = moveNdc.coerceIn(-1f, 1f)
            val rest = background - moveNdc
            val overlay = if (rest == 0f || scale <= 0f) 0f else (rest / scale).coerceIn(-1f, 1f)
            return background to overlay
        }
    }
}

/** The piece of this layer at [timeUs]: the last one starting at or before it (the first before 0). */
internal fun VideoLayer.pieceAt(timeUs: Long): Piece? {
    if (pieces.isEmpty()) return null
    var low = 0
    var high = pieces.size - 1
    while (low < high) {
        val middle = (low + high + 1) ushr 1
        if (pieces[middle].startUs <= timeUs) low = middle else high = middle - 1
    }
    return pieces[low]
}
