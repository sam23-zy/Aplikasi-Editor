package com.frameflow.studio.feature.editor.photo

import androidx.compose.ui.geometry.Offset
import com.frameflow.studio.core.media.gl.PixelSize
import com.frameflow.studio.core.media.photo.PhotoGeometry
import com.frameflow.studio.core.model.ImageLayer
import com.frameflow.studio.core.model.PhotoText
import com.frameflow.studio.feature.editor.TextBox
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** What the canvas picks and moves: an image layer, or a text. */
internal sealed interface CanvasItem {
    val id: String

    /** An image [layer], [aspect] wide for each unit high as shown upright. */
    data class Layer(val layer: ImageLayer, val aspect: Float) : CanvasItem {
        override val id: String get() = layer.id
    }

    /** A [text] whose words are drawn [box] large. */
    data class Text(val text: PhotoText, val box: TextBox) : CanvasItem {
        override val id: String get() = text.id
    }
}

/** What the canvas's gestures do to an image layer or a text, and which one a tap lands on. */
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

    /** [item] moved, sized and turned as a layer is; a text grows by its scale. */
    fun transform(item: CanvasItem, frame: PixelSize, panPx: Offset, zoom: Float, rotationDegrees: Float): CanvasItem = when (item) {
        is CanvasItem.Layer -> item.copy(layer = transform(item.layer, frame, panPx, zoom, rotationDegrees))
        is CanvasItem.Text -> {
            val placement = item.text.placement
            val moved = placement.copy(
                centerX = placement.centerX + panPx.x / frame.width,
                centerY = placement.centerY + panPx.y / frame.height,
                scale = placement.scale * zoom,
                rotationDegrees = placement.rotationDegrees + rotationDegrees,
            ).clamped()
            item.copy(text = item.text.copy(placement = moved))
        }
    }

    /**
     * The topmost of [layers] (bottom first) under the frame point [x], [y] (fractions of the
     * frame), or null. [aspects] holds each layer's width over height by layer id; a layer
     * missing from it is taken as square.
     */
    fun hit(layers: List<ImageLayer>, frame: PixelSize, aspects: Map<String, Float>, x: Float, y: Float): String? =
        layers.lastOrNull { PhotoGeometry.layerContains(it, frame, aspects[it.id] ?: SQUARE, x, y) }?.id

    /** The topmost of [items] (bottom first) under the frame point [x], [y], or null. */
    fun hit(items: List<CanvasItem>, frame: PixelSize, x: Float, y: Float): String? =
        items.lastOrNull { contains(it, frame, x, y) }?.id

    /** The item's corners (top-left, top-right, bottom-left, bottom-right) as frame fractions. */
    fun corners(item: CanvasItem, frame: PixelSize): FloatArray = when (item) {
        is CanvasItem.Layer -> PhotoGeometry.layerCorners(item.layer, frame, item.aspect).let { ndc ->
            FloatArray(8) { i -> if (i % 2 == 0) (ndc[i] + 1f) / 2f else (1f - ndc[i]) / 2f }
        }
        is CanvasItem.Text -> {
            val (width, height) = textSize(item, frame)
            val placement = item.text.placement
            val angle = Math.toRadians(placement.rotationDegrees.toDouble())
            val cos = cos(angle).toFloat()
            val sin = sin(angle).toFloat()
            FloatArray(8).also { out ->
                for (i in 0 until 4) {
                    val dx = (if (i % 2 == 0) -0.5f else 0.5f) * width
                    val dy = (if (i < 2) -0.5f else 0.5f) * height
                    out[2 * i] = placement.centerX + (dx * cos - dy * sin) / frame.width
                    out[2 * i + 1] = placement.centerY + (dx * sin + dy * cos) / frame.height
                }
            }
        }
    }

    private fun contains(item: CanvasItem, frame: PixelSize, x: Float, y: Float): Boolean = when (item) {
        is CanvasItem.Layer -> PhotoGeometry.layerContains(item.layer, frame, item.aspect, x, y)
        is CanvasItem.Text -> {
            val (width, height) = textSize(item, frame)
            val placement = item.text.placement
            val dx = (x - placement.centerX) * frame.width
            val dy = (y - placement.centerY) * frame.height
            val angle = Math.toRadians(placement.rotationDegrees.toDouble())
            val localX = dx * cos(angle) + dy * sin(angle)
            val localY = -dx * sin(angle) + dy * cos(angle)
            abs(localX) <= width / 2 && abs(localY) <= height / 2
        }
    }

    /** A text's width and height in pixels of [frame], at the scale it sits at. */
    private fun textSize(item: CanvasItem.Text, frame: PixelSize): Pair<Float, Float> {
        val grow = item.text.placement.scale / item.box.scale.coerceAtLeast(MIN_SCALE)
        return item.box.width * frame.width * grow to item.box.height * frame.height * grow
    }

    private const val SQUARE = 1f
    private const val MIN_SCALE = 1e-3f
}
