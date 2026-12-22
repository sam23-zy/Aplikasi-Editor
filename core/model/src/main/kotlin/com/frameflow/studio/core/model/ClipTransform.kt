package com.frameflow.studio.core.model

import kotlinx.serialization.Serializable

/**
 * The part of a clip's picture that is shown, as fractions of the displayed frame (after the
 * clip's rotation and flips), with y pointing down.
 */
@Serializable
data class CropRect(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f,
) {
    val isFull: Boolean get() = left == 0f && top == 0f && right == 1f && bottom == 1f

    /** Inside the frame, the right way round, and at least [MIN_SIDE] on each side. */
    val isValid: Boolean
        get() = left >= 0f && top >= 0f && right <= 1f && bottom <= 1f &&
            right - left >= MIN_SIDE - TOLERANCE && bottom - top >= MIN_SIDE - TOLERANCE

    /** The same part of the picture after the picture is turned 90° clockwise. */
    fun rotatedClockwise(): CropRect = CropRect(1f - bottom, left, 1f - top, right)

    /** The same part of the picture after the picture is mirrored left to right. */
    fun flippedHorizontally(): CropRect = CropRect(1f - right, top, 1f - left, bottom)

    /** The same part of the picture after the picture is mirrored top to bottom. */
    fun flippedVertically(): CropRect = CropRect(left, 1f - bottom, right, 1f - top)

    companion object {
        val Full = CropRect()

        /** Smallest crop side, as a fraction of the frame. */
        const val MIN_SIDE = 0.05f

        /** Room for rounding in crops computed from gestures. */
        private const val TOLERANCE = 1e-4f
    }
}

/**
 * How a clip's picture is turned, mirrored and cropped. Rendered in that order: rotate
 * clockwise, then flip as displayed, then crop, then fit into the project's canvas.
 */
@Serializable
data class ClipTransform(
    val rotationDegrees: Int = 0,
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false,
    val crop: CropRect = CropRect.Full,
) {
    val isIdentity: Boolean get() = rotationDegrees == 0 && !flipHorizontal && !flipVertical && crop.isFull

    val isValid: Boolean get() = rotationDegrees in QUARTER_TURNS && crop.isValid

    /**
     * Turns the picture a further 90° clockwise. The crop turns with it, and a flip made before
     * the turn becomes the other flip after it, so the picture keeps its look, only turned.
     */
    fun rotatedClockwise(): ClipTransform = copy(
        rotationDegrees = (rotationDegrees + 90) % 360,
        flipHorizontal = flipVertical,
        flipVertical = flipHorizontal,
        crop = crop.rotatedClockwise(),
    )

    fun flippedHorizontally(): ClipTransform = copy(flipHorizontal = !flipHorizontal, crop = crop.flippedHorizontally())

    fun flippedVertically(): ClipTransform = copy(flipVertical = !flipVertical, crop = crop.flippedVertically())

    private companion object {
        val QUARTER_TURNS = setOf(0, 90, 180, 270)
    }
}
