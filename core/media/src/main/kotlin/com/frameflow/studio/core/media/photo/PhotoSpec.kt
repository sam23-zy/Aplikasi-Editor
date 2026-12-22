package com.frameflow.studio.core.media.photo

import com.frameflow.studio.core.media.gl.PixelSize
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.ImageLayer
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.basePhoto

/**
 * A picture file: where it is, its pixel size as stored, and the clockwise turn (from its EXIF
 * data) that shows it upright.
 */
data class PhotoImage(val uri: String, val rotationDegrees: Int, val storedSize: PixelSize)

/** One image layer and the picture it shows. */
data class LayerImage(val layer: ImageLayer, val image: PhotoImage)

/** Everything needed to draw a photo project: the photo, its framing and colour, and its layers, bottom first. */
data class PhotoSpec(
    val base: PhotoImage,
    val transform: ClipTransform,
    val grade: ColorGrade,
    val layers: List<LayerImage>,
) {
    companion object {
        /** The document's photo, or null when it has none. A layer whose picture is not in the document is left out. */
        fun of(document: ProjectDocument): PhotoSpec? {
            val base = document.basePhoto ?: return null
            val assets = document.assets.associateBy { it.id }
            return PhotoSpec(
                base = base.photoImage(),
                transform = document.photo.transform,
                grade = document.photo.grade,
                layers = document.photo.layers.mapNotNull { layer -> assets[layer.assetId]?.let { LayerImage(layer, it.photoImage()) } },
            )
        }

        private fun MediaAsset.photoImage() = PhotoImage(uri, rotationDegrees, PixelSize(width, height))
    }
}
