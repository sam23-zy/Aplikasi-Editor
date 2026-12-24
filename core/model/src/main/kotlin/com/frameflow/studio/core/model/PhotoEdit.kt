package com.frameflow.studio.core.model

import kotlinx.serialization.Serializable

/**
 * An image placed over a photo project's photo. Its centre and width are fractions of the
 * output frame, so it keeps its place when the crop changes; its height follows its own shape.
 */
@Serializable
data class ImageLayer(
    val id: String,
    val assetId: String,
    val centerX: Float = 0.5f,
    val centerY: Float = 0.5f,
    val width: Float = DEFAULT_WIDTH,
    val rotationDegrees: Float = 0f,
    val opacity: Float = 1f,
) {
    /** The rotation wrapped into (−180, 180] and every other value clamped into its range. */
    fun normalized(): ImageLayer = copy(
        centerX = centerX.coerceIn(MIN_CENTER, MAX_CENTER),
        centerY = centerY.coerceIn(MIN_CENTER, MAX_CENTER),
        width = width.coerceIn(MIN_WIDTH, MAX_WIDTH),
        rotationDegrees = wrapDegrees(rotationDegrees),
        opacity = opacity.coerceIn(0f, 1f),
    )

    val isValid: Boolean
        get() = listOf(centerX, centerY, width, rotationDegrees, opacity).all { it.isFinite() } &&
            centerX in MIN_CENTER..MAX_CENTER && centerY in MIN_CENTER..MAX_CENTER &&
            width in MIN_WIDTH..MAX_WIDTH && rotationDegrees > -180f && rotationDegrees <= 180f &&
            opacity in 0f..1f

    companion object {
        const val DEFAULT_WIDTH = 0.4f
        const val MIN_WIDTH = 0.02f
        const val MAX_WIDTH = 4f
        const val MIN_CENTER = -0.5f
        const val MAX_CENTER = 1.5f
        const val MAX_LAYERS = 20

        private fun wrapDegrees(degrees: Float): Float {
            if (!degrees.isFinite()) return degrees
            val turned = ((degrees % 360f) + 360f) % 360f
            return if (turned > 180f) turned - 360f else turned
        }
    }
}

/**
 * A photo project's edits: how the photo is turned, flipped and cropped, its colour, the image
 * layers above it (bottom to top), the texts above those (bottom to top), a border, effects,
 * perspective, its subject cut out of the background, and portrait retouching. The photo itself
 * is the project's first image.
 */
@Serializable
data class PhotoEdit(
    val transform: ClipTransform = ClipTransform(),
    val grade: ColorGrade = ColorGrade(),
    val layers: List<ImageLayer> = emptyList(),
    val texts: List<PhotoText> = emptyList(),
    val border: PhotoBorder? = null,
    val effects: List<EffectChoice> = emptyList(),
    val perspective: Perspective = Perspective(),
    val cutout: PhotoCutout? = null,
    val retouch: PhotoRetouch? = null,
)

/** Words on a photo, placed like a title: [placement]'s centre is a fraction of the output frame. */
@Serializable
data class PhotoText(
    val id: String,
    val text: String,
    val style: TextStyle = TextStyle(),
    val placement: LayerPlacement = LayerPlacement(),
) {
    val isValid: Boolean
        get() = text.isNotBlank() &&
            text.codePointCount(0, text.length) <= TextClip.MAX_TEXT &&
            style.isValid &&
            placement.isValid

    companion object {
        const val MAX_TEXTS = 20
    }
}

/** A band inside the frame's edges, [width] of the frame's shorter side wide. */
@Serializable
data class PhotoBorder(
    val width: Float = 0.05f,
    val colorArgb: Int = 0xFFFFFFFF.toInt(),
) {
    val isValid: Boolean get() = width.isFinite() && width in 0f..MAX_WIDTH

    companion object {
        const val MAX_WIDTH = 0.2f
    }
}

/**
 * Straightens a photo taken at an angle. [vertical] above 0 narrows the top edge, below 0 the
 * bottom; [horizontal] above 0 narrows the right edge, below 0 the left. Each is −1..1.
 */
@Serializable
data class Perspective(
    val vertical: Float = 0f,
    val horizontal: Float = 0f,
) {
    val isValid: Boolean
        get() = vertical.isFinite() && horizontal.isFinite() && vertical in -1f..1f && horizontal in -1f..1f

    val isNone: Boolean get() = vertical == 0f && horizontal == 0f
}
