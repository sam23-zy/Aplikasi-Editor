package com.frameflow.studio.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The photo's subject cut out of its background. [maskUri] is the project's grey mask of the
 * subject, upright and the photo's size; [feather] softens its edge (0..1) and [edge] moves the
 * edge out (above 0) or in (below 0), −1..1.
 */
@Serializable
data class PhotoCutout(
    val maskUri: String,
    val background: CutoutBackground = CutoutBackground.None,
    val feather: Float = DEFAULT_FEATHER,
    val edge: Float = 0f,
) {
    val isValid: Boolean
        get() = OwnedMedia.isCutoutFile(maskUri) &&
            feather.isFinite() && feather in 0f..1f &&
            edge.isFinite() && edge in -1f..1f &&
            background.isValid

    /** The asset id of a photo shown behind the subject, if there is one. */
    val backgroundPhotoId: String? get() = (background as? CutoutBackground.Photo)?.assetId

    companion object {
        const val DEFAULT_FEATHER = 0.3f
    }
}

/** What shows behind the cut-out subject. */
@Serializable
sealed interface CutoutBackground {
    val isValid: Boolean

    /** Nothing: the photo is see-through outside the subject. */
    @Serializable
    @SerialName("none")
    data object None : CutoutBackground {
        override val isValid: Boolean get() = true
    }

    /** One opaque colour. */
    @Serializable
    @SerialName("colour")
    data class Colour(val argb: Long) : CutoutBackground {
        override val isValid: Boolean get() = argb in 0xFF000000..0xFFFFFFFF
    }

    /** The photo itself, blurred by [amount] (0..1). */
    @Serializable
    @SerialName("blur")
    data class Blur(val amount: Float = DEFAULT_AMOUNT) : CutoutBackground {
        override val isValid: Boolean get() = amount.isFinite() && amount in 0f..1f

        companion object {
            const val DEFAULT_AMOUNT = 0.5f
        }
    }

    /** Another photo of the project, covering the frame. */
    @Serializable
    @SerialName("photo")
    data class Photo(val assetId: String) : CutoutBackground {
        override val isValid: Boolean get() = assetId.isNotBlank()
    }
}
