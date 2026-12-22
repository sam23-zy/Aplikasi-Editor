package com.frameflow.studio.core.media.render

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.ConvolutionFunction1D
import androidx.media3.effect.GaussianFunction
import androidx.media3.effect.SeparableConvolution

/**
 * The blur of a blur transition: a Gaussian whose width follows the look's blur at each frame's
 * time, up to [maxSigmaFraction] of the frame's shorter side, [shortSidePx] pixels (a convolution
 * is not told the size of the frames it gets). Sharp outside the blur.
 */
@OptIn(UnstableApi::class)
class TransitionBlurEffect(
    val window: TransitionWindow,
    private val shortSidePx: Int,
    private val maxSigmaFraction: Float = MAX_SIGMA_FRACTION,
) : SeparableConvolution() {
    private val sharp = GaussianFunction(SHARP_SIGMA, STANDARD_DEVIATIONS)

    /** The Gaussian's standard deviation at [timeUs], in pixels. */
    fun sigmaAt(timeUs: Long): Float {
        val blur = TransitionMotion.look(window, timeUs).blur.coerceIn(0f, 1f)
        return (blur * maxSigmaFraction * shortSidePx).coerceAtLeast(SHARP_SIGMA)
    }

    override fun getConvolution(presentationTimeUs: Long): ConvolutionFunction1D {
        val sigma = sigmaAt(presentationTimeUs)
        return if (sigma <= SHARP_SIGMA) sharp else GaussianFunction(sigma, STANDARD_DEVIATIONS)
    }

    companion object {
        /** The narrowest Gaussian Media3 takes; it leaves the picture as it is. */
        const val SHARP_SIGMA = 0.01f
        const val MAX_SIGMA_FRACTION = 0.025f
        const val STANDARD_DEVIATIONS = 2f
    }
}
