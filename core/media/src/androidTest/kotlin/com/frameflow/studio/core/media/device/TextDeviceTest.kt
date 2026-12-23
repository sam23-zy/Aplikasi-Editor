package com.frameflow.studio.core.media.device

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.Easing
import com.frameflow.studio.core.model.Keyframe
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.TextAnimation
import com.frameflow.studio.core.model.TextClip
import com.frameflow.studio.core.model.TextEnter
import com.frameflow.studio.core.model.TextStyle
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.Transition
import com.frameflow.studio.core.model.TransitionKind
import com.frameflow.studio.core.model.addCaption
import com.frameflow.studio.core.model.addText
import com.frameflow.studio.core.model.setTransition
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Exports a black clip (3 s) with titles and captions over it, through the app's composition, and
 * looks at the frames that come out. The project is 4:3 at 640×480 like the clip, so nothing is
 * letterboxed. Titles are white, without a shadow, so every white pixel is a letter.
 */
@RunWith(AndroidJUnit4::class)
class TextDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val factory by lazy { DeviceMedia.factory(context) }
    private val black by lazy { TestMedia.solidVideo(context, Color.BLACK, "black", durationUs = 3_000_000) }
    private val white = TextStyle(size = 0.2f, shadowArgb = 0)

    @Test
    fun textAppearsOnlyInItsTime() {
        val file = export(overBlack().withText(TextClip("t1", startUs = 1_000_000, durationUs = 1_000_000, text = "MMMM", style = white)))

        assertTrue(DeviceMedia.frameAt(file, 1_500_000).whiteIn(CENTRE) > 0.05)
        assertEquals(0.0, DeviceMedia.frameAt(file, 500_000).whiteIn(CENTRE), 0.001)
        assertEquals(0.0, DeviceMedia.frameAt(file, 2_500_000).whiteIn(CENTRE), 0.001)
    }

    @Test
    fun textSitsWhereItIsPlaced() {
        val title = TextClip(
            "t1",
            startUs = 0,
            durationUs = 3_000_000,
            text = "MM",
            style = white.copy(size = 0.1f),
            placement = LayerPlacement(centerX = 0.25f, centerY = 0.25f),
        )
        val frame = DeviceMedia.frameAt(export(overBlack().withText(title)), 1_500_000)

        assertTrue(frame.whiteIn(Region(0.15f, 0.15f, 0.35f, 0.35f)) > 0.02)
        assertEquals(0.0, frame.whiteIn(Region(0.5f, 0f, 1f, 0.5f)), 0.001)
        assertEquals(0.0, frame.whiteIn(Region(0f, 0.5f, 0.5f, 1f)), 0.001)
        assertEquals(0.0, frame.whiteIn(Region(0.5f, 0.5f, 1f, 1f)), 0.001)
    }

    @Test
    fun captionSitsAtTheBottom() {
        val document = overBlack().addCaption(atUs = 500_000, newId = "q1", text = "MMMM", newTrackId = { "cap" }, nowMillis = 2)
        check(document.timeline.tracks.any { it.kind == TrackKind.CAPTIONS }) { "The cue was refused" }
        val frame = DeviceMedia.frameAt(export(document), 1_500_000)

        // New captions sit 8% of the height above the bottom.
        assertTrue(frame.whiteIn(Region(0.3f, 0.8f, 0.7f, 0.95f)) > 0.01)
        assertEquals(0.0, frame.whiteIn(Region(0f, 0f, 1f, 0.75f)), 0.001)
    }

    @Test
    fun fadeInIsPartlyTransparentHalfway() {
        val fading = TextClip(
            "t1",
            startUs = 500_000,
            durationUs = 2_400_000,
            text = "MMMM",
            style = white,
            animation = TextAnimation(enter = TextEnter.FADE, enterUs = 2_000_000),
        )
        val file = export(overBlack().withText(fading))

        // The fade's curve, 1 − (1 − a)³, is at ½ where a = 1 − ∛½ ≈ 0.206 of its 2 s.
        val halfway = DeviceMedia.frameAt(file, 500_000 + 413_000).brightestIn(CENTRE)
        val faded = DeviceMedia.frameAt(file, 2_700_000).brightestIn(CENTRE)
        assertTrue("halfway the letters are $halfway", halfway in 90..170)
        assertTrue("faded in they are $faded", faded > 220)
    }

    @Test
    fun translucentColoursBlendAsDrawn() {
        // A half-white box behind clear letters: Media3 mixes overlays as straight colour and
        // alpha, so the box must reach it unpremultiplied to come out at half grey, not a quarter.
        val boxed = TextStyle(size = 0.1f, colorArgb = 0, shadowArgb = 0, backgroundArgb = 0x80FFFFFF.toInt(), backgroundPadding = 1f)
        val frame = DeviceMedia.frameAt(export(overBlack().withText(TextClip("t1", 0, 3_000_000, "MM", style = boxed))), 1_500_000)

        val pixel = frame.getPixel(frame.width / 2, frame.height / 2)
        assertTrue("the box is ${Color.red(pixel)}, ${Color.green(pixel)}, ${Color.blue(pixel)}", Color.green(pixel) in 100..160)
    }

    @Test
    fun textOverATransitionStaysOnTop() {
        val red = TestMedia.solidVideo(context, Color.RED, "red", durationUs = 3_000_000)
        val blue = TestMedia.solidVideo(context, Color.BLUE, "blue", toneHz = 440.0)
        val clips = listOf(DeviceMedia.wholeClip(red, "c1"), Clip("c2", blue.id, startUs = 0, sourceStartUs = 0, sourceEndUs = blue.durationUs))
        val document = DeviceMedia.project(red, clips).copy(assets = listOf(red, blue))
            .setTransition("c2", Transition(TransitionKind.DISSOLVE, 1_000_000), nowMillis = 2)
            .withText(TextClip("t1", startUs = 2_000_000, durationUs = 1_000_000, text = "MMMM", style = white))
        check(document.durationUs == 4_000_000L) { "The test project lasts ${document.durationUs} µs" }

        val frame = DeviceMedia.frameAt(export(document), 2_500_000)

        assertTrue(frame.whiteIn(CENTRE) > 0.05)
        // Around the letters, the dissolve is halfway from red to blue.
        val corner = frame.getPixel(frame.width / 10, frame.height / 10)
        val (r, g, b) = Triple(Color.red(corner), Color.green(corner), Color.blue(corner))
        assertTrue("the corner is rgb($r, $g, $b)", r in 80..180 && b in 80..180 && g < 60)
    }

    @Test
    fun keyframedTitleMovesBetweenKeyframes() {
        val title = TextClip(
            "t1",
            startUs = 0,
            durationUs = 3_000_000,
            text = "MM",
            style = white.copy(size = 0.1f),
            keyframes = listOf(
                Keyframe(0, LayerPlacement(centerX = 0.25f), Easing.LINEAR),
                Keyframe(2_000_000, LayerPlacement(centerX = 0.75f)),
            ),
        )
        val file = export(overBlack().withText(title))

        val start = DeviceMedia.frameAt(file, 100_000)
        assertTrue(start.whiteIn(LEFT) > 0.02)
        assertEquals(0.0, start.whiteIn(RIGHT), 0.001)
        val end = DeviceMedia.frameAt(file, 2_000_000)
        assertTrue(end.whiteIn(RIGHT) > 0.02)
        assertEquals(0.0, end.whiteIn(LEFT), 0.001)
    }

    private fun overBlack(): ProjectDocument = DeviceMedia.project(black, listOf(DeviceMedia.wholeClip(black)))

    private fun ProjectDocument.withText(text: TextClip): ProjectDocument =
        addText(text, newTrackId = { "text" }, nowMillis = 2).also { placed ->
            check(placed.timeline.tracks.any { track -> track.texts.any { it.id == text.id } }) { "The title was refused" }
        }

    private fun export(document: ProjectDocument): File =
        DeviceMedia.export(context, checkNotNull(factory.build(document, offlineAssetIds = emptySet())))

    /** A part of the frame, in fractions of its width and height. */
    private class Region(val left: Float, val top: Float, val right: Float, val bottom: Float)

    /** The share of [region]'s pixels that are white. */
    private fun Bitmap.whiteIn(region: Region): Double {
        var white = 0
        var all = 0
        forEachPixel(region) { pixel ->
            all++
            if (Color.red(pixel) > 200 && Color.green(pixel) > 200 && Color.blue(pixel) > 200) white++
        }
        return white.toDouble() / all
    }

    /** The brightest grey in [region]: the highest of each pixel's lowest channel. */
    private fun Bitmap.brightestIn(region: Region): Int {
        var brightest = 0
        forEachPixel(region) { pixel -> brightest = maxOf(brightest, minOf(Color.red(pixel), Color.green(pixel), Color.blue(pixel))) }
        return brightest
    }

    private inline fun Bitmap.forEachPixel(region: Region, action: (Int) -> Unit) {
        for (y in (region.top * height).toInt() until (region.bottom * height).toInt().coerceAtMost(height)) {
            for (x in (region.left * width).toInt() until (region.right * width).toInt().coerceAtMost(width)) action(getPixel(x, y))
        }
    }

    private companion object {
        val CENTRE = Region(0.4f, 0.4f, 0.6f, 0.6f)
        val LEFT = Region(0.05f, 0.4f, 0.45f, 0.6f)
        val RIGHT = Region(0.55f, 0.4f, 0.95f, 0.6f)
    }
}
