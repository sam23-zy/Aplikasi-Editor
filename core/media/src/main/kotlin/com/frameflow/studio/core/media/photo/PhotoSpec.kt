package com.frameflow.studio.core.media.photo

import com.frameflow.studio.core.media.gl.PixelSize
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.CutoutBackground
import com.frameflow.studio.core.model.EffectChoice
import com.frameflow.studio.core.model.ImageLayer
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.Perspective
import com.frameflow.studio.core.model.PhotoBorder
import com.frameflow.studio.core.model.PhotoRetouch
import com.frameflow.studio.core.model.PhotoText
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.basePhoto

/**
 * A picture file: where it is, its pixel size as stored, and the clockwise turn (from its EXIF
 * data) that shows it upright.
 */
data class PhotoImage(val uri: String, val rotationDegrees: Int, val storedSize: PixelSize)

/** One image layer and the picture it shows. */
data class LayerImage(val layer: ImageLayer, val image: PhotoImage)

/**
 * The photo's subject cut out: the grey mask of the subject at [maskUri] (upright, the photo's
 * shape), what shows behind it, and its edge's softness and shift (see PhotoCutout). A photo
 * [background] is drawn from [backgroundImage]; null when that picture is not in the project.
 */
data class CutoutSpec(
    val maskUri: String,
    val background: CutoutBackground,
    val backgroundImage: PhotoImage?,
    val feather: Float,
    val edge: Float,
)

/**
 * Everything needed to draw a photo project: the photo, its framing, colour, retouching, cut-out,
 * perspective and effects, its layers bottom first, then its texts bottom first and its border.
 */
data class PhotoSpec(
    val base: PhotoImage,
    val transform: ClipTransform,
    val grade: ColorGrade,
    val layers: List<LayerImage>,
    val texts: List<PhotoText> = emptyList(),
    val border: PhotoBorder? = null,
    val effects: List<EffectChoice> = emptyList(),
    val perspective: Perspective = Perspective(),
    val cutout: CutoutSpec? = null,
    val retouch: PhotoRetouch? = null,
) {
    /** Whether the photo is see-through outside its subject: cut out with nothing behind it. */
    val isTransparent: Boolean get() = cutout?.background == CutoutBackground.None

    /**
     * Whether the picture goes through frame-sized passes on the GPU: for retouching, a cut-out, a
     * perspective or an effect that shows.
     */
    val needsPasses: Boolean
        get() = retouch?.isActive == true || cutout != null || !perspective.isNone || effects.any { it.intensity > 0f }

    companion object {
        /**
         * The document's photo, or null when it has none. Every picture's URI, the mask's among them,
         * is the one [uriOf] gives for it (a project's own files are opened from its folder). A
         * layer whose picture is not in the document is left out.
         */
        fun of(document: ProjectDocument, uriOf: (String) -> String = { it }): PhotoSpec? {
            val base = document.basePhoto ?: return null
            val assets = document.assets.associateBy { it.id }
            val photo = document.photo
            return PhotoSpec(
                base = base.photoImage(uriOf),
                transform = photo.transform,
                grade = photo.grade,
                layers = photo.layers.mapNotNull { layer -> assets[layer.assetId]?.let { LayerImage(layer, it.photoImage(uriOf)) } },
                texts = photo.texts,
                border = photo.border,
                effects = photo.effects,
                perspective = photo.perspective,
                cutout = photo.cutout?.let { cutout ->
                    CutoutSpec(
                        maskUri = uriOf(cutout.maskUri),
                        background = cutout.background,
                        backgroundImage = cutout.backgroundPhotoId?.let(assets::get)?.photoImage(uriOf),
                        feather = cutout.feather,
                        edge = cutout.edge,
                    )
                },
                retouch = photo.retouch,
            )
        }

        private fun MediaAsset.photoImage(uriOf: (String) -> String) = PhotoImage(uriOf(uri), rotationDegrees, PixelSize(width, height))
    }
}
