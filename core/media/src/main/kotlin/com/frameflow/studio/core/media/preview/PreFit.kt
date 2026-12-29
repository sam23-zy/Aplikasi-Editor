package com.frameflow.studio.core.media.preview

import android.graphics.Matrix
import androidx.annotation.OptIn
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.MatrixTransformation
import com.frameflow.studio.core.model.Clip
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * How much a picture can be shrunk before its colour, effects, key and mask, so that they work on
 * the pixels the frame shows rather than on a 4K source's. A picture is drawn at the fit into the
 * frame ([Presentation.LAYOUT_SCALE_TO_FIT][androidx.media3.effect.Presentation.LAYOUT_SCALE_TO_FIT])
 * times its placement's zoom, so it keeps that many pixels and the look is the same.
 */
internal object PreFit {

    /** The factor (below 1) a picture of width × height is first shrunk by, or null when it is drawn at its own size or larger. */
    fun scale(width: Int, height: Int, frameWidth: Int, frameHeight: Int, largestPlacementScale: Float): Float? {
        if (width <= 0 || height <= 0 || frameWidth <= 0 || frameHeight <= 0) return null
        val zoom = largestPlacementScale.takeIf { it.isFinite() && it > 0f } ?: 1f
        val drawn = min(frameWidth.toFloat() / width, frameHeight.toFloat() / height) * zoom
        return drawn.takeIf { it < 1f }
    }

    /**
     * The largest scale the clip's placement and keyframes reach (1 when it has neither). Neither
     * easing overshoots its end points (smooth is a smoothstep), so a keyframe's scale is the most
     * the motion between two keyframes reaches.
     */
    fun largestPlacementScale(clip: Clip): Float =
        clip.keyframes.maxOfOrNull { it.placement.scale }?.let { maxOf(it, clip.placement.scale) } ?: clip.placement.scale
}

/** Shrinks its input to [PreFit.scale] of it, worked out from the input's own size, so rotation and crop are already in it. */
@OptIn(UnstableApi::class)
internal class PreFitEffect(val frameWidth: Int, val frameHeight: Int, val largestPlacementScale: Float) : MatrixTransformation {

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        val scale = scaleFor(inputWidth, inputHeight) ?: return Size(inputWidth, inputHeight)
        return Size((inputWidth * scale).roundToInt().coerceAtLeast(1), (inputHeight * scale).roundToInt().coerceAtLeast(1))
    }

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean = scaleFor(inputWidth, inputHeight) == null

    /** The picture fills its smaller output: the size changes, the picture's shape does not. */
    override fun getMatrix(presentationTimeUs: Long): Matrix = Matrix()

    private fun scaleFor(width: Int, height: Int): Float? = PreFit.scale(width, height, frameWidth, frameHeight, largestPlacementScale)
}
