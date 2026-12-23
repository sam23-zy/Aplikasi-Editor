package com.frameflow.studio.core.media.device

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.media.device.DeviceMedia.colourAt
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.Easing
import com.frameflow.studio.core.model.Keyframe
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.Timeline
import com.frameflow.studio.core.model.Track
import com.frameflow.studio.core.model.TrackKind
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Exports a blue main clip with a red overlay over it, through the app's layered composition, and
 * looks at the frames that come out. Both clips are 4:3 like the project, so only a placement
 * changes where they show.
 */
@RunWith(AndroidJUnit4::class)
class OverlayDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val factory by lazy { DeviceMedia.factory(context) }
    private val blue by lazy { TestMedia.solidVideo(context, Color.BLUE, "blue", toneHz = 440.0) }
    private val red by lazy { TestMedia.solidVideo(context, Color.RED, "red") }

    @Test
    fun overlayIsDrawnAtItsPlacement() {
        val frame = frameAt(overBlue(LayerPlacement(0.25f, 0.25f, 0.5f)), 1_000_000)

        assertEquals("red", frame.colourAt(0.25f, 0.25f))
        assertEquals("blue", frame.colourAt(0.75f, 0.75f))
        assertEquals("blue", frame.colourAt(0.75f, 0.25f))
    }

    @Test
    fun overlayOpacityMixesWithTheMainLayer() {
        val frame = frameAt(overBlue(LayerPlacement(opacity = 0.5f)), 1_000_000)

        val pixel = frame.getPixel(frame.width / 2, frame.height / 2)
        val actual = Triple(Color.red(pixel), Color.green(pixel), Color.blue(pixel))
        assertTrue(
            "half a red overlay over blue is $actual",
            abs(actual.first - 128) <= MIX_TOLERANCE && actual.second <= MIX_TOLERANCE && abs(actual.third - 128) <= MIX_TOLERANCE,
        )
    }

    @Test
    fun letterboxShowsTheMainLayer() {
        // A 9:16 frame: the 4:3 overlay is letterboxed, and the main clip, zoomed to fill the
        // frame, shows above and below it.
        val tall = overBlue(LayerPlacement(), mainPlacement = LayerPlacement(scale = 3f))
            .copy(canvas = Canvas(AspectRatio.Portrait9x16, ResolutionPreset.P480, frameRate = 30))
        val frame = frameAt(tall, 1_000_000)

        assertEquals("blue", frame.colourAt(0.5f, 0.05f))
        assertEquals("red", frame.colourAt(0.5f, 0.5f))
        assertEquals("blue", frame.colourAt(0.5f, 0.95f))
    }

    @Test
    fun keyframedOverlayMovesBetweenKeyframes() {
        val small = LayerPlacement(scale = 0.3f)
        val moving = listOf(Keyframe(0, small.copy(centerX = 0.25f), Easing.LINEAR), Keyframe(2_000_000, small.copy(centerX = 0.75f)))
        val file = export(overBlue(small, keyframes = moving))

        val early = DeviceMedia.frameAt(file, 100_000)
        assertEquals("red", early.colourAt(0.25f, 0.5f))
        assertEquals("blue", early.colourAt(0.5f, 0.5f))
        val middle = DeviceMedia.frameAt(file, 1_000_000)
        assertEquals("red", middle.colourAt(0.5f, 0.5f))
        assertEquals("blue", middle.colourAt(0.25f, 0.5f))
        assertEquals("blue", middle.colourAt(0.75f, 0.5f))
    }

    @Test
    fun mainClipZoomShowsTheLeftHalf() {
        // Red on the left, blue on the right; centred on the right edge at twice the size, the
        // left half fills the frame.
        val twoColours = TestMedia.twoColourVideo(context)
        val zoomed = DeviceMedia.wholeClip(twoColours).copy(placement = LayerPlacement(centerX = 1f, centerY = 0.5f, scale = 2f))
        val frame = frameAt(DeviceMedia.project(twoColours, listOf(zoomed)), 1_000_000)

        assertEquals("red", frame.colourAt(0.1f, 0.5f))
        assertEquals("red", frame.colourAt(0.9f, 0.5f))
    }

    /** The blue clip on the main track, zoomed to [mainPlacement], under the red one at [placement] on an overlay track. */
    private fun overBlue(placement: LayerPlacement, keyframes: List<Keyframe> = emptyList(), mainPlacement: LayerPlacement = LayerPlacement()): ProjectDocument {
        val main = DeviceMedia.wholeClip(blue, "c1").copy(placement = mainPlacement)
        val overlay = DeviceMedia.wholeClip(red, "o1").copy(placement = placement, keyframes = keyframes)
        val document = DeviceMedia.project(blue, listOf(main))
        return document.copy(
            assets = listOf(blue, red),
            timeline = Timeline(document.timeline.tracks + Track("ov", TrackKind.OVERLAY, listOf(overlay))),
        )
    }

    private fun frameAt(document: ProjectDocument, timeUs: Long): Bitmap = DeviceMedia.frameAt(export(document), timeUs)

    private fun export(document: ProjectDocument) =
        DeviceMedia.export(context, checkNotNull(factory.build(document, offlineAssetIds = emptySet())))

    private companion object {
        /** As loose as the transition test's dissolve: video's colour conversion shifts a mix a little. */
        const val MIX_TOLERANCE = 40
    }
}
