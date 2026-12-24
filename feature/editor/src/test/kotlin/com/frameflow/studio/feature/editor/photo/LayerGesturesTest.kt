package com.frameflow.studio.feature.editor.photo

import androidx.compose.ui.geometry.Offset
import com.frameflow.studio.core.media.gl.PixelSize
import com.frameflow.studio.core.model.ImageLayer
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.PhotoText
import com.frameflow.studio.core.model.TextStyle
import com.frameflow.studio.feature.editor.TextBox
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.Test

class LayerGesturesTest {
    private val frame = PixelSize(100, 50)
    private val layer = ImageLayer(id = "a", assetId = "x", centerX = 0.5f, centerY = 0.5f, width = 0.4f)

    @Test
    fun panMovesByFrameFraction() {
        val moved = LayerGestures.transform(layer, PixelSize(100, 100), Offset(10f, -20f), zoom = 1f, rotationDegrees = 0f)

        assertEquals(0.6f, moved.centerX, 1e-5f)
        assertEquals(0.3f, moved.centerY, 1e-5f)
        assertEquals(layer.width, moved.width)
        assertEquals(0f, moved.rotationDegrees)
    }

    @Test
    fun panStopsWhereTheLayerMayGo() {
        val moved = LayerGestures.transform(layer, frame, Offset(1_000f, -1_000f), zoom = 1f, rotationDegrees = 0f)

        assertEquals(ImageLayer.MAX_CENTER, moved.centerX)
        assertEquals(ImageLayer.MIN_CENTER, moved.centerY)
    }

    @Test
    fun zoomScalesWidthAndClamps() {
        assertEquals(0.8f, LayerGestures.transform(layer, frame, Offset.Zero, zoom = 2f, rotationDegrees = 0f).width, 1e-5f)
        assertEquals(ImageLayer.MAX_WIDTH, LayerGestures.transform(layer, frame, Offset.Zero, zoom = 100f, rotationDegrees = 0f).width)
        assertEquals(ImageLayer.MIN_WIDTH, LayerGestures.transform(layer, frame, Offset.Zero, zoom = 0.001f, rotationDegrees = 0f).width)
    }

    @Test
    fun twistRotatesAndWraps() {
        assertEquals(10f, LayerGestures.transform(layer, frame, Offset.Zero, zoom = 1f, rotationDegrees = 10f).rotationDegrees, 1e-4f)
        val past = LayerGestures.transform(layer.copy(rotationDegrees = 170f), frame, Offset.Zero, zoom = 1f, rotationDegrees = 30f)
        assertEquals(-160f, past.rotationDegrees, 1e-4f)
    }

    @Test
    fun theLayerKeepsItsPictureAndFade() {
        val faded = layer.copy(opacity = 0.3f)

        val moved = LayerGestures.transform(faded, frame, Offset(5f, 5f), zoom = 1.5f, rotationDegrees = 45f)

        assertEquals(faded.id, moved.id)
        assertEquals(faded.assetId, moved.assetId)
        assertEquals(0.3f, moved.opacity)
    }

    @Test
    fun hitPicksTheTopmost() {
        val bottom = ImageLayer(id = "bottom", assetId = "x", centerX = 0.5f, centerY = 0.5f, width = 0.6f)
        val top = ImageLayer(id = "top", assetId = "y", centerX = 0.6f, centerY = 0.5f, width = 0.2f)
        val aspects = mapOf("bottom" to 1f, "top" to 1f)

        assertEquals("top", LayerGestures.hit(listOf(bottom, top), frame, aspects, x = 0.6f, y = 0.5f))
        assertEquals("bottom", LayerGestures.hit(listOf(bottom, top), frame, aspects, x = 0.3f, y = 0.5f))
        assertEquals("bottom", LayerGestures.hit(listOf(top, bottom), frame, aspects, x = 0.6f, y = 0.5f), "the last is on top")
    }

    @Test
    fun hitFollowsTheLayersTurnAndShape() {
        // 80 px wide and 20 px tall in a 100 × 50 frame.
        val wide = ImageLayer(id = "w", assetId = "x", centerX = 0.5f, centerY = 0.5f, width = 0.8f)
        val aspects = mapOf("w" to 4f)

        assertEquals("w", LayerGestures.hit(listOf(wide), frame, aspects, x = 0.8f, y = 0.5f))
        assertNull(LayerGestures.hit(listOf(wide), frame, aspects, x = 0.5f, y = 0.1f))
        val upright = wide.copy(rotationDegrees = 90f)
        assertNull(LayerGestures.hit(listOf(upright), frame, aspects, x = 0.8f, y = 0.5f))
        assertEquals("w", LayerGestures.hit(listOf(upright), frame, aspects, x = 0.5f, y = 0.1f))
    }

    @Test
    fun tapOnNothingIsNull() {
        assertNull(LayerGestures.hit(listOf(layer), frame, mapOf("a" to 1f), x = 0.05f, y = 0.05f))
        assertNull(LayerGestures.hit(emptyList(), frame, emptyMap(), x = 0.5f, y = 0.5f))
    }

    @Test
    fun aLayerWithoutAKnownShapeIsTakenAsSquare() {
        // 40 px wide, so 40 px tall when its shape is not known: 5 to 45 px down a 50 px frame.
        assertEquals("a", LayerGestures.hit(listOf(layer), frame, emptyMap(), x = 0.5f, y = 0.15f))
        assertNull(LayerGestures.hit(listOf(layer), frame, emptyMap(), x = 0.5f, y = 0.05f))
    }

    @Test
    fun aTextIsHitWithinTheBoxItIsDrawnIn() {
        val square = PixelSize(100, 100)
        val words = CanvasItem.Text(PhotoText("t", "Hello"), TextBox(width = 0.3f, height = 0.1f, scale = 1f))

        assertEquals("t", LayerGestures.hit(listOf(words), square, x = 0.5f, y = 0.5f))
        assertEquals("t", LayerGestures.hit(listOf(words), square, x = 0.64f, y = 0.54f))
        assertNull(LayerGestures.hit(listOf(words), square, x = 0.5f, y = 0.56f), "half its height is 0.05")

        val twice = words.copy(text = words.text.copy(placement = LayerPlacement(scale = 2f)))
        assertEquals("t", LayerGestures.hit(listOf(twice), square, x = 0.5f, y = 0.58f), "drawn twice as large")
        val measuredLarge = words.copy(box = TextBox(width = 0.6f, height = 0.2f, scale = 2f))
        assertNull(LayerGestures.hit(listOf(measuredLarge), square, x = 0.5f, y = 0.56f), "a box measured at scale 2 is halved at scale 1")

        val turned = words.copy(text = words.text.copy(placement = LayerPlacement(rotationDegrees = 90f)))
        assertEquals("t", LayerGestures.hit(listOf(turned), square, x = 0.5f, y = 0.64f), "turned upright")
        assertNull(LayerGestures.hit(listOf(turned), square, x = 0.6f, y = 0.5f))
    }

    @Test
    fun textsAboveTheLayersAreHitFirst() {
        val logo = CanvasItem.Layer(ImageLayer(id = "l", assetId = "x", width = 0.6f), aspect = 1f)
        val words = CanvasItem.Text(PhotoText("t", "Hello"), TextBox(width = 0.3f, height = 0.1f, scale = 1f))

        assertEquals("t", LayerGestures.hit(listOf(logo, words), frame, x = 0.5f, y = 0.5f))
        assertEquals("l", LayerGestures.hit(listOf(logo, words), frame, x = 0.5f, y = 0.7f), "below the words, the logo")
        assertNull(LayerGestures.hit(listOf(logo, words), frame, x = 0.05f, y = 0.05f))
    }

    @Test
    fun aTextMovesGrowsAndTurnsLikeALayer() {
        val words = CanvasItem.Text(PhotoText("t", "Hello", TextStyle(bold = false)), TextBox(width = 0.3f, height = 0.1f, scale = 1f))

        val moved = LayerGestures.transform(words, PixelSize(100, 100), Offset(10f, -20f), zoom = 2f, rotationDegrees = 10f) as CanvasItem.Text

        assertEquals(0.6f, moved.text.placement.centerX, 1e-5f)
        assertEquals(0.3f, moved.text.placement.centerY, 1e-5f)
        assertEquals(2f, moved.text.placement.scale, 1e-5f)
        assertEquals(10f, moved.text.placement.rotationDegrees, 1e-4f)
        assertEquals("Hello", moved.text.text)
        assertEquals(TextStyle(bold = false), moved.text.style)
        assertEquals(words.box, moved.box, "the box is redrawn later; its scale says how")
        val far = LayerGestures.transform(words, PixelSize(100, 100), Offset(1_000f, 0f), zoom = 1_000f, rotationDegrees = 0f) as CanvasItem.Text
        assertEquals(LayerPlacement.MAX_CENTER, far.text.placement.centerX)
        assertEquals(LayerPlacement.MAX_SCALE, far.text.placement.scale)
    }

    @Test
    fun aLayerItemMovesAsTheLayerDoes() {
        val item = CanvasItem.Layer(layer, aspect = 2f)

        val moved = LayerGestures.transform(item, frame, Offset(10f, 5f), zoom = 1.5f, rotationDegrees = 20f) as CanvasItem.Layer

        assertEquals(LayerGestures.transform(layer, frame, Offset(10f, 5f), zoom = 1.5f, rotationDegrees = 20f), moved.layer)
        assertEquals(2f, moved.aspect)
    }
}
