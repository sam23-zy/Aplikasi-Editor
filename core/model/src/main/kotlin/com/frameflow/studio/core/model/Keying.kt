package com.frameflow.studio.core.model

import kotlinx.serialization.Serializable

/**
 * Makes one colour of an overlay transparent. [strength] widens the range of colours cleared,
 * [softness] the soft edge around it, and [spill] how much of the colour's cast is taken out of
 * what stays.
 */
@Serializable
data class ChromaKey(
    val colorArgb: Int = DEFAULT_COLOR,
    val strength: Float = 0.4f,
    val softness: Float = 0.2f,
    val spill: Float = 0.5f,
) {
    val isValid: Boolean get() = strength.unit() && softness.unit() && spill.unit()

    companion object {
        /** Chroma green. */
        const val DEFAULT_COLOR = 0xFF00B140.toInt()
    }
}

@Serializable
enum class MaskShape { LINEAR, MIRROR, CIRCLE, RECTANGLE }

/**
 * Shows part of an overlay. Every measure is in fractions of the overlay's own picture, after its
 * crop and turns: [centerX] of its width, [centerY], [width] and [height] of its height and width.
 * [rotationDegrees] turns the mask clockwise; [feather] softens its edge; [roundness] rounds a
 * rectangle's corners; [invert] shows the outside instead.
 */
@Serializable
data class LayerMask(
    val shape: MaskShape,
    val centerX: Float = 0.5f,
    val centerY: Float = 0.5f,
    val width: Float = 0.5f,
    val height: Float = 0.5f,
    val rotationDegrees: Float = 0f,
    val feather: Float = 0.05f,
    val roundness: Float = 0f,
    val invert: Boolean = false,
) {
    val isValid: Boolean
        get() = centerX.unit() && centerY.unit() &&
            width.inRange(MIN_SIZE, MAX_SIZE) && height.inRange(MIN_SIZE, MAX_SIZE) &&
            rotationDegrees.inRange(-180f, 180f) &&
            feather.unit() && roundness.unit()

    companion object {
        const val MIN_SIZE = 0.02f
        const val MAX_SIZE = 2f
    }
}

private fun Float.unit(): Boolean = inRange(0f, 1f)

private fun Float.inRange(low: Float, high: Float): Boolean = isFinite() && this in low..high
