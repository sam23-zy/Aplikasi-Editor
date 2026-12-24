package com.frameflow.studio.core.media.art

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
class FrameArtTest {
    private fun draw(frame: FrameArt, width: Int = 540, height: Int = 960) =
        assertNotNull(ArtPainter.draw(OwnedMedia.frameUri(frame.id, width, height)))

    @Test
    fun thereAreSixFrames() {
        assertEquals(listOf("instant", "film", "vignette", "dots", "thirds", "corners"), FrameArt.entries.map { it.id })
    }

    @Test
    fun everyFrameLeavesTheCentreClear() {
        FrameArt.entries.forEach { frame ->
            val picture = draw(frame)
            assertEquals(0, picture.alphaAt(270, 480), "$frame")
            assertEquals(540, picture.width)
            assertEquals(960, picture.height)
        }
    }

    @Test
    fun everyFrameDrawsAtTheEdges() {
        FrameArt.entries.forEach { frame ->
            assertTrue(draw(frame).drawsInEdgeBand(0.1f), "$frame")
            assertTrue(draw(frame, 960, 540).drawsInEdgeBand(0.1f), "$frame wide")
        }
    }

    @Test
    fun theBorderedFramesAreOpaqueAtTheirEdges() {
        listOf(FrameArt.INSTANT, FrameArt.FILM, FrameArt.VIGNETTE).forEach { frame ->
            assertTrue(draw(frame).drawsInEdgeBand(0.1f, minAlpha = 254), "$frame")
        }
    }

    @Test
    fun theInstantBorderIsThickerAtTheBottom() {
        val instant = draw(FrameArt.INSTANT)
        val short = 540

        assertEquals(255, instant.alphaAt(270, (0.04f * short).toInt()), "the top band")
        assertEquals(0, instant.alphaAt(270, (0.08f * short).toInt()), "below the top band")
        assertEquals(255, instant.alphaAt(270, 960 - (0.18f * short).toInt()), "the bottom band is deeper")
        assertEquals(0, instant.alphaAt(270, 960 - (0.22f * short).toInt()))
    }

    @Test
    fun filmBandsRunAlongTheLongEdges() {
        val tall = draw(FrameArt.FILM)
        assertEquals(255, tall.alphaAt(10, 480), "left band of a tall frame")
        assertEquals(0, tall.alphaAt(270, 10), "no band across the top")
        val wide = draw(FrameArt.FILM, 960, 540)
        assertEquals(255, wide.alphaAt(480, 10), "top band of a wide frame")
        assertEquals(0, wide.alphaAt(10, 270))
    }
}
