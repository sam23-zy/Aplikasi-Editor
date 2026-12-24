package com.frameflow.studio.core.media.art

import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.model.OwnedMedia
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BackdropTest {
    @Test
    fun thereAreTwelveSolidsAndEightGradients() {
        assertEquals(
            listOf("ink", "graphite", "slate", "fog", "snow", "sand", "blush", "coral", "crimson", "amber", "moss", "cobalt"),
            Backdrop.entries.filterNot { it.isGradient }.map { it.id },
        )
        assertEquals(
            listOf("sunset", "ocean", "aurora", "peach", "dusk", "mint", "ember", "lilac"),
            Backdrop.entries.filter { it.isGradient }.map { it.id },
        )
        assertEquals(Backdrop.entries.take(12), Backdrop.entries.filterNot { it.isGradient }, "solids come first")
    }

    @Test
    fun solidsAreOpaqueAndDistinct() {
        val solids = Backdrop.entries.filterNot { it.isGradient }
        assertTrue(solids.all { Color.alpha(it.topArgb) == 255 && it.topArgb == it.bottomArgb })
        assertEquals(solids.size, solids.map { it.topArgb }.toSet().size)
        assertTrue(Backdrop.entries.all { Color.alpha(it.bottomArgb) == 255 })
    }

    @Test
    fun aSolidFillsEveryPixel() {
        val card = assertNotNull(ArtPainter.draw(OwnedMedia.backgroundUri("coral", 108, 192)))

        val pixels = IntArray(card.width * card.height).also { card.getPixels(it, 0, card.width, 0, 0, card.width, card.height) }
        assertTrue(pixels.all { it == Backdrop.CORAL.topArgb })
    }

    @Test
    fun aGradientRunsTopToBottom() {
        val sunset = Backdrop.SUNSET
        val card = assertNotNull(ArtPainter.draw(OwnedMedia.backgroundUri(sunset.id, 1080, 1920)))

        assertTrue(channelsNear(sunset.topArgb, card.getPixel(540, 0), 3), Integer.toHexString(card.getPixel(540, 0)))
        assertTrue(channelsNear(sunset.bottomArgb, card.getPixel(540, 1919), 3), Integer.toHexString(card.getPixel(540, 1919)))
        assertEquals(card.getPixel(0, 960), card.getPixel(1079, 960), "each row is one colour")
    }

    @Test
    fun theSizeFollowsTheUri() {
        val card = assertNotNull(ArtPainter.draw("ff-bg:sunset-1080x1920"))
        assertEquals(1080, card.width)
        assertEquals(1920, card.height)
        val wide = assertNotNull(ArtPainter.draw("ff-bg:ink-1920x1080"))
        assertEquals(1920, wide.width)
        assertEquals(1080, wide.height)
    }

    @Test
    fun anUnknownBackdropIsNoArt() {
        assertEquals(null, ArtPainter.draw("ff-bg:nothing-1080x1920"))
    }
}
