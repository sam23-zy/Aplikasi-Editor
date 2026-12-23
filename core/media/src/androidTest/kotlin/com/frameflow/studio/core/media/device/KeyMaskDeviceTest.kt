package com.frameflow.studio.core.media.device

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.media.device.DeviceMedia.colourAt
import com.frameflow.studio.core.model.ChromaKey
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.LayerMask
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.MaskShape
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.Timeline
import com.frameflow.studio.core.model.Track
import com.frameflow.studio.core.model.TrackKind
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Exports a blue main clip with an overlay over it, keyed or masked, through the app's layered
 * composition, and reads the frame at 1 s: where the overlay is cleared, the blue shows through.
 */
@RunWith(AndroidJUnit4::class)
class KeyMaskDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val factory by lazy { DeviceMedia.factory(context) }
    private val blue by lazy { TestMedia.solidVideo(context, Color.BLUE, "blue", toneHz = 440.0) }
    private val red by lazy { TestMedia.solidVideo(context, Color.RED, "red") }
    private val circle = LayerMask(MaskShape.CIRCLE, width = 0.5f, height = 0.5f, feather = 0f)

    @Test
    fun greenBecomesTransparent() {
        val greenAndRed = TestMedia.splitVideo(context, ChromaKey.DEFAULT_COLOR, Color.RED)

        val frame = frameOver(greenAndRed) { it.copy(chromaKey = ChromaKey()) }

        assertEquals("blue", frame.colourAt(0.25f, 0.5f))
        assertEquals("red", frame.colourAt(0.75f, 0.5f))
    }

    @Test
    fun circleMaskShowsTheCentreAndHidesTheCorners() {
        val frame = frameOver(red) { it.copy(mask = circle) }

        assertEquals("red", frame.colourAt(0.5f, 0.5f))
        for ((x, y) in CORNERS) assertEquals("at ($x, $y)", "blue", frame.colourAt(x, y))
    }

    @Test
    fun invertSwapsTheMask() {
        val frame = frameOver(red) { it.copy(mask = circle.copy(invert = true)) }

        assertEquals("blue", frame.colourAt(0.5f, 0.5f))
        for ((x, y) in CORNERS) assertEquals("at ($x, $y)", "red", frame.colourAt(x, y))
    }

    @Test
    fun linearMaskKeepsTheTopHalf() {
        val frame = frameOver(red) { it.copy(mask = LayerMask(MaskShape.LINEAR, feather = 0f)) }

        assertEquals("red", frame.colourAt(0.5f, 0.25f))
        assertEquals("blue", frame.colourAt(0.5f, 0.75f))
    }

    @Test
    fun maskFollowsTheOverlaysPlacement() {
        val frame = frameOver(red) { it.copy(mask = circle, placement = LayerPlacement(0.25f, 0.25f, 0.5f)) }

        assertEquals("red", frame.colourAt(0.25f, 0.25f))
        assertEquals("blue", frame.colourAt(0.05f, 0.05f))
        assertEquals("blue", frame.colourAt(0.75f, 0.75f))
    }

    /** The frame at 1 s of the blue clip on the main track under [overlay], changed by [change], on an overlay track. */
    private fun frameOver(overlay: MediaAsset, change: (Clip) -> Clip): Bitmap {
        val main = DeviceMedia.wholeClip(blue, "c1")
        val over = change(DeviceMedia.wholeClip(overlay, "o1"))
        val document: ProjectDocument = DeviceMedia.project(blue, listOf(main)).let {
            it.copy(assets = listOf(blue, overlay), timeline = Timeline(it.timeline.tracks + Track("ov", TrackKind.OVERLAY, listOf(over))))
        }
        val file = DeviceMedia.export(context, checkNotNull(factory.build(document, offlineAssetIds = emptySet())))
        return DeviceMedia.frameAt(file, 1_000_000)
    }

    private companion object {
        val CORNERS = listOf(0.05f to 0.05f, 0.95f to 0.05f, 0.05f to 0.95f, 0.95f to 0.95f)
    }
}
