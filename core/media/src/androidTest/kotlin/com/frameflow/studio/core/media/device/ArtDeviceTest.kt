package com.frameflow.studio.core.media.device

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.media.art.ArtLibrary
import com.frameflow.studio.core.media.art.ArtPainter
import com.frameflow.studio.core.media.art.Backdrop
import com.frameflow.studio.core.media.art.FrameArt
import com.frameflow.studio.core.media.art.StickerArt
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.OwnedMedia
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.ShapeKind
import com.frameflow.studio.core.model.ShapeSpec
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.Transition
import com.frameflow.studio.core.model.TransitionKind
import com.frameflow.studio.core.model.addBackgroundCard
import com.frameflow.studio.core.model.addFrameOverlay
import com.frameflow.studio.core.model.addOverlay
import com.frameflow.studio.core.model.setItemPlacement
import com.frameflow.studio.core.model.setTransition
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The app's own pictures on the phone: drawn, kept as files and exported over real video, with
 * their see-through parts showing what is beneath; and the canvas colour around clips that do not
 * fill the frame. Every project here is 9:16 at 480p, and its 4:3 clips are letterboxed unless
 * they are zoomed to fill.
 */
@RunWith(AndroidJUnit4::class)
class ArtDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dirs = DeviceMedia.directories(context)
    private val art = ArtLibrary(dirs, Dispatchers.IO)
    private val factory by lazy { DeviceMedia.factory(context) }
    private val red by lazy { TestMedia.solidVideo(context, Color.RED, "red", durationUs = 3_000_000) }
    private val blue by lazy { TestMedia.solidVideo(context, Color.BLUE, "blue", toneHz = 440.0) }

    @After
    fun clear() {
        dirs.art.deleteRecursively()
    }

    @Test
    fun stickersShapesCardsAndFramesExport() {
        val star = picture(OwnedMedia.shapeUri(ShapeSpec(ShapeKind.STAR, Backdrop.AMBER.topArgb, filled = true)), "Star")
        val heart = picture(StickerArt.HEART.uri, "Heart")
        val card = picture(OwnedMedia.backgroundUri(Backdrop.SNOW.id, 1080, 1920), "Snow")
        val frame = picture(OwnedMedia.frameUri(FrameArt.INSTANT.id, 1080, 1920), "Instant")
        var lanes = 0
        val newLane = { "lane${lanes++}" }
        // The red clip is zoomed to fill the frame, so whatever is see-through above it shows red.
        val document = tall(DeviceMedia.wholeClip(red, "red").copy(placement = FILL))
            .addBackgroundCard(card, atUs = 0, lengthUs = 2_000_000, newId = "card", nowMillis = 2)
            .addOverlay(star, atUs = 0, newId = "star", newTrackId = newLane, nowMillis = 3)
            .addOverlay(heart, atUs = 0, newId = "heart", newTrackId = newLane, nowMillis = 4)
            .setItemPlacement("heart", HEART_PLACE, timeUs = 0, nowMillis = 5)
            .addFrameOverlay(frame, atUs = 0, newId = "frame", newTrackId = newLane, nowMillis = 6)
        assertEquals(listOf("red", "card"), document.timeline.mainTrack?.clips?.map { it.id })
        // Each on a lane of its own, as the editor adds them: three lanes, the most there can be.
        val lanesOfArt = document.timeline.tracks.filter { it.kind == TrackKind.OVERLAY }.map { lane -> lane.clips.map { it.id } }
        assertEquals(setOf(listOf("star"), listOf("heart"), listOf("frame")), lanesOfArt.toSet())
        assertEquals(5_000_000L, document.durationUs)

        val file = export(document)

        val early = DeviceMedia.frameAt(file, 1_000_000)
        assertNear("the Instant frame's paper, deeper at the bottom", PAPER, early, 0.5f, 0.95f)
        assertNear("the star in the middle", Backdrop.AMBER.topArgb, early, 0.5f, 0.5f)
        assertNear("the heart", HEART_RED, early, HEART_PLACE.centerX, HEART_PLACE.centerY)
        // The heart's square is clear in its bottom left corner: the red video shows through there,
        // so the sticker's transparency survives into the export (lost, it would be black).
        val (cornerX, cornerY) = HEART_CLEAR_CORNER
        assertNear("the video through the heart's clear corner", Color.RED, early, cornerX, cornerY)

        val late = DeviceMedia.frameAt(file, 4_000_000)
        assertNear("the card through the frame's clear middle", Backdrop.SNOW.topArgb, late, 0.5f, 0.5f)
        assertNear("the frame lasts to the end", PAPER, late, 0.5f, 0.95f)
    }

    @Test
    fun allArtDrawsWithinTenSeconds() {
        val uris = StickerArt.entries.map { it.uri } +
            ShapeKind.entries.map { OwnedMedia.shapeUri(ShapeSpec(it, Backdrop.CORAL.topArgb, filled = true)) } +
            Backdrop.entries.map { OwnedMedia.backgroundUri(it.id, 1080, 1920) } +
            FrameArt.entries.map { OwnedMedia.frameUri(it.id, 1080, 1920) }
        assertEquals(30 + 8 + 20 + 6, uris.size)
        val pixels = IntArray(1080 * 1920)
        var drawingMs = 0L

        // Each picture is drawn and let go before the next, as the app makes them: the thirty-odd
        // megabytes a few full-size cards take are never held at once.
        for (uri in uris) {
            val start = SystemClock.elapsedRealtime()
            val picture = checkNotNull(ArtPainter.draw(uri)) { "$uri draws nothing" }
            drawingMs += SystemClock.elapsedRealtime() - start
            try {
                val size = checkNotNull(ArtPainter.size(uri))
                assertEquals(uri, size.width to size.height, picture.width to picture.height)
                assertTrue("$uri is not blank", picture.hasPaint(pixels))
            } finally {
                picture.recycle()
            }
        }

        // Logged as a warning, which the CI script prints for every class, so the time is read on a pass too.
        Log.w("FfDiag", "drawing all ${uris.size} pictures took $drawingMs ms")
        assertTrue("drawing all ${uris.size} took $drawingMs ms", drawingMs < 10_000)
    }

    @Test
    fun aCanvasColourShowsAroundAFittedClip() {
        val frame = DeviceMedia.frameAt(export(tall(DeviceMedia.wholeClip(red, "red"), canvasArgb = MOSS)), 1_000_000)

        assertNear("above the clip", MOSS.toInt(), frame, 0.5f, 0.1f)
        assertNear("the clip", Color.RED, frame, 0.5f, 0.5f)
        assertNear("below the clip", MOSS.toInt(), frame, 0.5f, 0.9f)
    }

    @Test
    fun aCanvasColourShowsAroundLayers() {
        // An overlay makes a frame of layers; the canvas fills what they all leave.
        val heart = picture(StickerArt.HEART.uri, "Heart")
        val document = tall(DeviceMedia.wholeClip(red, "red"), canvasArgb = MOSS)
            .addOverlay(heart, atUs = 0, newId = "heart", newTrackId = { "lane" }, nowMillis = 2)
        assertEquals(1, document.timeline.tracks.count { it.kind == TrackKind.OVERLAY })

        val frame = DeviceMedia.frameAt(export(document), 1_000_000)

        assertNear("above the clip", MOSS.toInt(), frame, 0.5f, 0.1f)
        assertNear("below the clip", MOSS.toInt(), frame, 0.5f, 0.9f)
        assertNear("the clip beside the sticker", Color.RED, frame, 0.1f, 0.5f)
        assertNear("the sticker", HEART_RED, frame, 0.5f, 0.5f)
    }

    @Test
    fun aTransitionIsSetOverTheCanvasColour() {
        // Red then blue, wiped right at 2–3 s: halfway, both parts' letterboxes are the canvas, not black.
        val clips = listOf(DeviceMedia.wholeClip(red, "c1"), Clip("c2", blue.id, startUs = 0, sourceStartUs = 0, sourceEndUs = blue.durationUs))
        val document = tall(*clips.toTypedArray(), canvasArgb = MOSS)
            .let { it.copy(assets = listOf(red, blue)) }
            .setTransition("c2", Transition(TransitionKind.WIPE_RIGHT, 1_000_000), nowMillis = 2)
        assertEquals(4_000_000L, document.durationUs)

        val frame = DeviceMedia.frameAt(export(document), 2_500_000)

        assertNear("the incoming clip", Color.BLUE, frame, 0.25f, 0.5f)
        assertNear("the outgoing clip", Color.RED, frame, 0.75f, 0.5f)
        for (x in listOf(0.25f, 0.75f)) {
            assertNear("above both at $x", MOSS.toInt(), frame, x, 0.1f)
            assertNear("below both at $x", MOSS.toInt(), frame, x, 0.9f)
        }
    }

    /** The picture [uri] names, drawn into its file as the app keeps it, as a photo asset. */
    private fun picture(uri: String, name: String): MediaAsset {
        runBlocking { art.ensure(uri) }
        return checkNotNull(art.asset(uri, name, nowMillis = 1)) { "$uri is not a picture the app draws" }
    }

    /** A 9:16 project at 480p holding [clips] of the red video on its main track, over [canvasArgb]. */
    private fun tall(vararg clips: Clip, canvasArgb: Long = 0xFF000000): ProjectDocument {
        val document = DeviceMedia.project(red, clips.toList())
        return document.copy(canvas = Canvas(AspectRatio.Portrait9x16, ResolutionPreset.P480, frameRate = 30, backgroundArgb = canvasArgb))
    }

    private fun export(document: ProjectDocument): File =
        DeviceMedia.export(context, checkNotNull(factory.build(document, offlineAssetIds = emptySet())))

    /** Whether any pixel of the picture is painted; [pixels] holds the largest picture's pixels. */
    private fun Bitmap.hasPaint(pixels: IntArray): Boolean {
        getPixels(pixels, 0, width, 0, 0, width, height)
        for (i in 0 until width * height) if (pixels[i] ushr 24 != 0) return true
        return false
    }

    private fun assertNear(what: String, expectedArgb: Int, frame: Bitmap, xFraction: Float, yFraction: Float) {
        val pixel = frame.getPixel(
            (xFraction * frame.width).toInt().coerceIn(0, frame.width - 1),
            (yFraction * frame.height).toInt().coerceIn(0, frame.height - 1),
        )
        val actual = listOf(Color.red(pixel), Color.green(pixel), Color.blue(pixel))
        val expected = listOf(Color.red(expectedArgb), Color.green(expectedArgb), Color.blue(expectedArgb))
        assertTrue(
            "$what at ($xFraction, $yFraction): expected rgb$expected ± $TOLERANCE, got rgb$actual",
            actual.zip(expected).all { (a, e) -> abs(a - e) <= TOLERANCE },
        )
    }

    private companion object {
        /** Loose enough for video's colour conversion and compression, tight enough to tell the colours here apart. */
        const val TOLERANCE = 48

        /** Zooms a 4:3 clip past the height of a 9:16 frame. */
        val FILL = LayerPlacement(scale = 3f)

        /** The heart, up and to the left, clear of the star in the middle. */
        val HEART_PLACE = LayerPlacement(centerX = 0.3f, centerY = 0.25f, scale = 0.4f)

        /**
         * A point a twelfth in from the bottom left corner of the heart's square, far from the heart.
         * The square, fitted to the width and scaled, is 0.4 of the frame's width on each side: 0.4 of
         * the width across and 0.4 × 9/16 of the height down.
         */
        val HEART_CLEAR_CORNER: Pair<Float, Float> = run {
            val across = HEART_PLACE.scale
            val down = HEART_PLACE.scale * 9f / 16f
            (HEART_PLACE.centerX - across / 2 + across / 12) to (HEART_PLACE.centerY + down / 2 - down / 12)
        }

        /** The heart sticker's red. */
        const val HEART_RED = 0xFFFF4D5E.toInt()

        /** The Instant frame's paper. */
        const val PAPER = 0xFFF8F7F3.toInt()

        /** The canvas colour here, the app's moss: a green far from the clips' red and blue, black and white. */
        val MOSS: Long = Backdrop.MOSS.topArgb.toLong() and 0xFFFFFFFF
    }
}
