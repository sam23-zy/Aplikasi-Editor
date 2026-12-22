package com.frameflow.studio.core.media.device

import android.content.Context
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.media.device.DeviceMedia.colourAt
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.Transition
import com.frameflow.studio.core.model.TransitionKind
import com.frameflow.studio.core.model.setTransition
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Exports a red clip (3 s, 1 kHz tone) then a blue one (2 s, 440 Hz) joined by a 1 s transition
 * at 2–3 s, through the app's layered composition, and looks at the frames and listens to the
 * sound that come out. The project is 4:3 like the clips, so nothing is letterboxed.
 */
@RunWith(AndroidJUnit4::class)
class TransitionDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val factory by lazy { DeviceMedia.factory(context) }
    private val red by lazy { TestMedia.solidVideo(context, Color.RED, "red", durationUs = 3_000_000) }
    private val blue by lazy { TestMedia.solidVideo(context, Color.BLUE, "blue", toneHz = 440.0) }

    @Test
    fun dissolveIsHalfwayAtItsMiddle() {
        val pixel = DeviceMedia.frameAt(export(TransitionKind.DISSOLVE), MIDDLE_US).let { it.getPixel(it.width / 2, it.height / 2) }

        val expected = Triple(128, 0, 128)
        val actual = Triple(Color.red(pixel), Color.green(pixel), Color.blue(pixel))
        assertTrue(
            "the middle of a dissolve is $actual",
            abs(actual.first - expected.first) <= 40 && abs(actual.second - expected.second) <= 40 && abs(actual.third - expected.third) <= 40,
        )
    }

    @Test
    fun slideLeftCoversTheRightHalfAtItsMiddle() {
        val frame = DeviceMedia.frameAt(export(TransitionKind.SLIDE_LEFT), MIDDLE_US)

        assertEquals("blue", frame.colourAt(0.75f, 0.5f))
        assertEquals("red", frame.colourAt(0.25f, 0.5f))
    }

    @Test
    fun wipeRightRevealsTheLeftHalfAtItsMiddle() {
        val frame = DeviceMedia.frameAt(export(TransitionKind.WIPE_RIGHT), MIDDLE_US)

        assertEquals("blue", frame.colourAt(0.25f, 0.5f))
        assertEquals("red", frame.colourAt(0.75f, 0.5f))
    }

    @Test
    fun dipToBlackIsBlackAtItsMiddle() {
        val frame = DeviceMedia.frameAt(export(TransitionKind.DIP_BLACK), MIDDLE_US)

        assertEquals("black", frame.colourAt(0.5f, 0.5f))
    }

    @Test
    fun transitionLayerGapsShowNothing() {
        // At 1 s the transition layer is a gap: its black placeholder must not cover the red.
        val frame = DeviceMedia.frameAt(export(TransitionKind.DISSOLVE), 1_000_000)

        for (x in listOf(0.1f, 0.5f, 0.9f)) {
            for (y in listOf(0.1f, 0.5f, 0.9f)) assertEquals("at $x, $y", "red", frame.colourAt(x, y))
        }
    }

    @Test
    fun exportFrameRateIsTheProjects() {
        val file = export(TransitionKind.DISSOLVE)

        assertEquals(4_000_000.0, DeviceMedia.durationUs(file).toDouble(), 100_000.0)
        assertEquals(30.0, DeviceMedia.framesPerSecond(file), 1.5)
    }

    @Test
    fun crossfadeSwapsTheTonesAtEqualPower() {
        val pcm = DeviceMedia.decodePcm(export(TransitionKind.DISSOLVE))

        val redAlone = pcm.toneLevel(1_000.0, 500_000, 1_500_000)
        val blueAlone = pcm.toneLevel(440.0, 3_300_000, 3_800_000)
        val redMiddle = pcm.toneLevel(1_000.0, 2_450_000, 2_550_000)
        val blueMiddle = pcm.toneLevel(440.0, 2_450_000, 2_550_000)
        assertTrue("red alone: $redAlone", redAlone > 0.2)
        assertTrue("blue alone: $blueAlone", blueAlone > 0.2)
        // Equal power: each is at sin(π/4) ≈ 0.71 of its own level halfway through.
        assertTrue("red at the middle: $redMiddle of $redAlone", redMiddle in 0.5 * redAlone..0.9 * redAlone)
        assertTrue("blue at the middle: $blueMiddle of $blueAlone", blueMiddle in 0.5 * blueAlone..0.9 * blueAlone)
    }

    private fun joined(kind: TransitionKind): ProjectDocument {
        val clips = listOf(DeviceMedia.wholeClip(red, "c1"), Clip("c2", blue.id, startUs = 0, sourceStartUs = 0, sourceEndUs = blue.durationUs))
        val document = DeviceMedia.project(red, clips).let { it.copy(assets = listOf(red, blue)) }
            .setTransition("c2", Transition(kind, 1_000_000), nowMillis = 2)
        check(document.durationUs == 4_000_000L) { "The test project lasts ${document.durationUs} µs" }
        return document
    }

    private fun export(kind: TransitionKind): File =
        DeviceMedia.export(context, checkNotNull(factory.build(joined(kind), offlineAssetIds = emptySet())))

    private companion object {
        const val MIDDLE_US = 2_500_000L
    }
}
