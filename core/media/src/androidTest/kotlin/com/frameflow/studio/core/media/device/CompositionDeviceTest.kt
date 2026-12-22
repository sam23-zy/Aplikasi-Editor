package com.frameflow.studio.core.media.device

import android.content.Context
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.media.device.DeviceMedia.colourAt
import com.frameflow.studio.core.media.color.BuiltInLutSource
import com.frameflow.studio.core.media.preview.CompositionFactory
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.FilterChoice
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.CropRect
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.splitClip
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Exports real media through the same composition the preview plays and checks what comes out:
 * lengths, where the colours land, and whether there is sound. The test video is 320×240 with a
 * red left half and a blue right half; the project is 4:3 at 480p, so the output is 640×480.
 */
@RunWith(AndroidJUnit4::class)
class CompositionDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val asset by lazy { TestMedia.twoColourVideo(context) }
    private val whole by lazy { DeviceMedia.wholeClip(asset) }

    @Test
    fun trimmedClipExportsAtItsTrimmedLength() {
        val file = export(DeviceMedia.project(asset, listOf(whole.copy(sourceStartUs = 500_000, sourceEndUs = 1_500_000))))

        assertLength(1_000_000, toleranceUs = 50_000, file)
    }

    @Test
    fun splitClipsKeepTheOriginalLength() {
        val split = DeviceMedia.project(asset, listOf(whole)).splitClip("c1", 1_000_000, "c2", nowMillis = 2)
        assertEquals(2, split.timeline.clips.size)

        assertLength(TestMedia.DURATION_US, toleranceUs = 70_000, export(split))
    }

    @Test
    fun doubleSpeedHalvesTheLength() {
        assertLength(1_000_000, toleranceUs = 100_000, export(DeviceMedia.project(asset, listOf(whole.copy(speed = 2f)))))
    }

    @Test
    fun halfSpeedDoublesTheLength() {
        assertLength(4_000_000, toleranceUs = 100_000, export(DeviceMedia.project(asset, listOf(whole.copy(speed = 0.5f)))))
    }

    @Test
    fun flipHorizontalSwapsTheColours() {
        val frame = frameOf(ClipTransform(flipHorizontal = true))

        assertEquals("blue", frame.colourAt(0.25f, 0.5f))
        assertEquals("red", frame.colourAt(0.75f, 0.5f))
    }

    @Test
    fun cropToTheLeftHalfShowsOnlyRed() {
        val frame = frameOf(ClipTransform(crop = CropRect(0f, 0f, 0.5f, 1f)))

        assertEquals("red", frame.colourAt(0.5f, 0.5f))
        // The 2:3 crop is letterboxed into the 4:3 frame.
        assertEquals("black", frame.colourAt(0.05f, 0.5f))
    }

    @Test
    fun rotatingClockwisePutsTheLeftHalfOnTop() {
        val frame = frameOf(ClipTransform(rotationDegrees = 90))

        assertEquals("red", frame.colourAt(0.5f, 0.25f))
        assertEquals("blue", frame.colourAt(0.5f, 0.75f))
        assertEquals("black", frame.colourAt(0.05f, 0.5f))
    }

    @Test
    fun silentVolumeRemovesTheSound() {
        val silent = DeviceMedia.audioRms(export(DeviceMedia.project(asset, listOf(whole.copy(volume = 0f)))))
        val normal = DeviceMedia.audioRms(export(DeviceMedia.project(asset, listOf(whole))))

        assertTrue("silent clip was at $silent", silent < 0.01)
        assertTrue("normal clip was at $normal", normal > 0.1)
    }

    @Test
    fun monoLookExportsGrey() {
        val mono = whole.copy(grade = ColorGrade(filter = FilterChoice.builtin("mono")))
        val frame = DeviceMedia.frameAt(export(DeviceMedia.project(asset, listOf(mono))), 500_000)

        assertEquals("the ungraded left half is red", "red", frameOf(ClipTransform()).colourAt(0.25f, 0.5f))
        for (x in listOf(0.15f, 0.3f, 0.7f, 0.85f)) for (y in listOf(0.25f, 0.5f, 0.75f)) {
            val pixel = frame.getPixel((x * frame.width).toInt(), (y * frame.height).toInt())
            val channels = listOf(Color.red(pixel), Color.green(pixel), Color.blue(pixel))
            assertTrue("($x, $y) is $channels", channels.max() - channels.min() <= 12)
        }
    }

    private fun frameOf(transform: ClipTransform) =
        DeviceMedia.frameAt(export(DeviceMedia.project(asset, listOf(whole.copy(transform = transform)))), 500_000)

    private fun export(document: ProjectDocument): File =
        DeviceMedia.export(context, checkNotNull(CompositionFactory(BuiltInLutSource()).build(document, offlineAssetIds = emptySet())))

    private fun assertLength(expectedUs: Long, toleranceUs: Long, file: File) {
        val actualUs = DeviceMedia.durationUs(file)
        assertTrue("expected $expectedUs µs ± $toleranceUs, got $actualUs", abs(actualUs - expectedUs) <= toleranceUs)
    }
}
