package com.frameflow.studio.core.media.art

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.model.ArtSizes
import com.frameflow.studio.core.model.OwnedMedia
import com.frameflow.studio.core.model.ShapeKind
import com.frameflow.studio.core.model.ShapeSpec
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShapeArtTest {
    private val yellow = 0xFFFFCC00.toInt()

    private fun draw(kind: ShapeKind, filled: Boolean, argb: Int = yellow) =
        assertNotNull(ArtPainter.draw(OwnedMedia.shapeUri(ShapeSpec(kind, argb, filled))))

    @Test
    fun aFilledCircleCoversTheCentreAndLeavesCornersClear() {
        val circle = draw(ShapeKind.CIRCLE, filled = true)

        assertEquals(ArtSizes.STICKER_PX, circle.width)
        assertEquals(ArtSizes.STICKER_PX, circle.height)
        assertEquals(yellow, circle.getPixel(512, 512))
        assertEquals(0, circle.alphaAt(4, 4))
    }

    @Test
    fun anOutlinedCircleLeavesTheCentreClear() {
        val ring = draw(ShapeKind.CIRCLE, filled = false)

        assertEquals(0, ring.alphaAt(512, 512))
        assertEquals(255, ring.alphaAt(512, 112))
        assertEquals(0, ring.alphaAt(512, 40), "the outline stays inside the margin")
    }

    @Test
    fun everyKindDrawsSomethingBothWays() {
        ShapeKind.entries.forEach { kind ->
            listOf(true, false).forEach { filled ->
                val share = draw(kind, filled).coveredShare()
                assertTrue(share in 0.01f..0.9f, "$kind filled=$filled covers $share")
            }
        }
    }

    @Test
    fun filledShapesCoverMoreThanOutlines() {
        ShapeKind.entries.forEach { kind ->
            assertTrue(draw(kind, true).coveredShare() > draw(kind, false).coveredShare(), "$kind")
        }
    }

    @Test
    fun everyFilledShapeSpansItsBox() {
        ShapeKind.entries.forEach { kind ->
            val shape = draw(kind, filled = true)
            val pixels = IntArray(1024 * 1024).also { shape.getPixels(it, 0, 1024, 0, 0, 1024, 1024) }
            val drawn = pixels.indices.filter { (pixels[it] ushr 24) > 0 }
            val width = drawn.maxOf { it % 1024 } - drawn.minOf { it % 1024 }
            val height = drawn.maxOf { it / 1024 } - drawn.minOf { it / 1024 }
            assertTrue(maxOf(width, height) >= 800, "$kind spans $width x $height")
        }
    }

    @Test
    fun theLineRunsThroughTheMiddle() {
        listOf(true, false).forEach { filled ->
            val line = draw(ShapeKind.LINE, filled)
            assertEquals(255, line.alphaAt(512, 512), "filled=$filled")
            assertEquals(0, line.alphaAt(512, 200), "filled=$filled")
        }
    }

    @Test
    fun aTranslucentColourStaysTranslucent() {
        val square = draw(ShapeKind.RECT, filled = true, argb = 0x80FFFFFF.toInt())

        assertTrue(square.alphaAt(512, 512) in 126..130)
    }

    @Test
    fun aPreviewIsSmall() {
        val preview = assertNotNull(ArtPainter.preview(OwnedMedia.shapeUri(ShapeSpec(ShapeKind.STAR, yellow, true)), 96))

        assertEquals(96, preview.width)
        assertEquals(96, preview.height)
        assertEquals(yellow, preview.getPixel(48, 48))
    }

    @Test
    fun otherUrisAreNotArt() {
        assertNull(ArtPainter.draw("ff-sound:whoosh"))
        assertNull(ArtPainter.draw("content://media/external/images/media/1"))
    }
}
