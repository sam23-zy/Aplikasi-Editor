package com.frameflow.studio.core.media.art

import android.graphics.BitmapFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.media.files.MediaDirectories
import com.frameflow.studio.core.model.OwnedMedia
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StickerArtTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun draw(sticker: StickerArt) = assertNotNull(ArtPainter.draw(sticker.uri), sticker.id)

    @Test
    fun thereAreThirtyStickersWithWellFormedIds() {
        assertEquals(
            listOf(
                "heart", "star", "sparkle", "arrow", "speech", "thought", "badge", "party-hat", "balloons", "crown",
                "flame", "music-note", "camera", "plane", "map-pin", "sun", "moon", "cloud", "rainbow", "trophy",
                "gift", "cake", "lightning", "clapper", "smile", "confetti", "burst", "flower", "gem", "check",
            ),
            StickerArt.entries.map { it.id },
        )
        StickerArt.entries.forEach { assertEquals(it.id, OwnedMedia.stickerId(it.uri)) }
        assertEquals(StickerArt.CROWN, StickerArt.byId("crown"))
    }

    @Test
    fun everyStickerStaysInsideItsMargin() {
        StickerArt.entries.forEach { sticker ->
            val picture = draw(sticker)
            assertEquals(1024, picture.width)
            assertFalse(picture.drawsInEdgeBand(0.04f), "${sticker.id} reaches the outer 4 %")
        }
    }

    @Test
    fun everyStickerCoversAFairShare() {
        StickerArt.entries.forEach { sticker ->
            val share = draw(sticker).coveredShare()
            assertTrue(share in 0.05f..0.85f, "${sticker.id} covers $share")
        }
    }

    @Test
    fun stickersAreTheSameEveryTime() {
        StickerArt.entries.forEach { sticker -> assertEquals(draw(sticker).pixelHash(), draw(sticker).pixelHash(), sticker.id) }
    }

    @Test
    fun everyStickerLooksDifferent() {
        assertEquals(30, StickerArt.entries.map { draw(it).pixelHash() }.toSet().size)
    }

    @Test
    fun stickersHaveAWhiteEdge() {
        val heart = draw(StickerArt.HEART)
        // Straight down from the middle, the first drawn pixel is the white die-cut edge.
        val firstDrawn = (0 until 1024).first { y -> heart.alphaAt(512, y) == 255 }
        assertEquals(0xFFFFFFFF.toInt(), heart.getPixel(512, firstDrawn + 2))
    }

    @Test
    fun theLibraryMakesStickerFiles() = runTest {
        val root = folder.root
        val dirs = MediaDirectories(
            File(root, "projects"), File(root, "sounds"), File(root, "fonts"), File(root, "waveforms"), File(root, "analysis"),
            File(root, "music"), File(root, "assets"), File(root, "templates"), File(root, "placeholders"),
        )
        val file = ArtLibrary(dirs, Dispatchers.Unconfined).ensure("ff-sticker:heart")

        val decoded = assertNotNull(BitmapFactory.decodeFile(file.path))
        assertEquals(1024, decoded.width)
        assertEquals(1024, decoded.height)
        assertEquals(96, assertNotNull(ArtPainter.preview("ff-sticker:gem", 96)).width)
    }
}
