package com.frameflow.studio.feature.editor.photo

import androidx.compose.ui.geometry.Offset
import com.frameflow.studio.core.media.gl.PixelSize
import com.frameflow.studio.core.media.photo.PhotoGeometry
import com.frameflow.studio.core.model.ImageLayer

/** What the canvas's gestures do to an image layer, and which layer a tap lands on. */
internal object LayerGestures {
    /**
     * [layer] moved by [panPx] (pixels of a [frame] the size the photo is shown at), [zoom] times
     * as wide, turned [rotationDegrees] clockwise, and put back in range.
     */
    fun transform(layer: ImageLayer, frame: PixelSize, panPx: Offset, zoom: Float, rotationDegrees: Float): ImageLayer =
        layer.copy(
            centerX = layer.centerX + panPx.x / frame.width,
            centerY = layer.centerY + panPx.y / frame.height,
            width = layer.width * zoom,
            rotationDegrees = layer.rotationDegrees + rotationDegrees,
        ).normalized()

    /**
     * The topmost of [layers] (bottom first) under the frame point [x], [y] (fractions of the
     * frame), or null. [aspects] holds each layer's width over height by layer id; a layer
     * missing from it is taken as square.
     */
    fun hit(layers: List<ImageLayer>, frame: PixelSize, aspects: Map<String, Float>, x: Float, y: Float): String? =
        layers.lastOrNull { PhotoGeometry.layerContains(it, frame, aspects[it.id] ?: SQUARE, x, y) }?.id

    private const val SQUARE = 1f
}
