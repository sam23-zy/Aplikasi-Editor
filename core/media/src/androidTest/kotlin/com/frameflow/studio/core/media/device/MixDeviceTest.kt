package com.frameflow.studio.core.media.device

import android.content.Context
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.media.device.DeviceMedia.colourAt
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.Timeline
import com.frameflow.studio.core.model.Track
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.addAudio
import com.frameflow.studio.core.model.extractAudio
import com.frameflow.studio.core.model.setClipFades
import com.frameflow.studio.core.model.setClipSpeed
import com.frameflow.studio.core.model.setClipVolume
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Exports real sound through the app's composition and listens to what comes out, tone by tone:
 * the main track's own sound, sound lanes mixed under it, fades, and offline clips keeping time.
 * The test videos are 2 s long with a half-scale tone, 1 kHz unless said otherwise.
 */
@RunWith(AndroidJUnit4::class)
class MixDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val factory by lazy { DeviceMedia.factory(context) }
    private val red by lazy { TestMedia.solidVideo(context, Color.RED, "red") }

    @Test
    fun musicIsMixedUnderTheVideo() {
        val music = TestMedia.toneAudio(context, hz = 440.0, seconds = 2.0, amplitude = 0.3)
        val document = withRed().addAudio(music, atUs = 0, newId = "m1", newTrackId = { "a1" }, nowMillis = 2)

        val pcm = DeviceMedia.decodePcm(export(document))

        assertAbove(0.1, pcm.toneLevel(1_000.0, 200_000, 1_800_000), "the video's tone")
        assertAbove(0.1, pcm.toneLevel(440.0, 200_000, 1_800_000), "the music")
    }

    @Test
    fun fadeInRisesFromSilence() {
        val document = withRed().setClipFades("c1", fadeInUs = 1_000_000, fadeOutUs = 0, nowMillis = 2)

        val pcm = DeviceMedia.decodePcm(export(document))

        val start = pcm.toneLevel(1_000.0, 0, 100_000)
        val full = pcm.toneLevel(1_000.0, 1_200_000, 1_500_000)
        assertAbove(0.2, full, "after the fade")
        assertTrue("start $start against $full", start < full / 5)
    }

    @Test
    fun fadeFollowsTheTimelineAtDoubleSpeed() {
        // A 4 s tone played twice as fast fills the 2 s project; its fade-in lasts 1 s of the project.
        val tone = TestMedia.toneAudio(context, hz = 440.0, seconds = 4.0, amplitude = 0.5)
        val document = withRed().setClipVolume("c1", 0f, nowMillis = 2)
            .addAudio(tone, atUs = 0, newId = "m1", newTrackId = { "a1" }, nowMillis = 2, fitToProject = false)
            .setClipSpeed("m1", 2f, nowMillis = 2)
            .setClipFades("m1", fadeInUs = 1_000_000, fadeOutUs = 0, nowMillis = 2)
        assertEquals(2_000_000L, document.timeline.clips.single { it.id == "m1" }.durationUs)

        val pcm = DeviceMedia.decodePcm(export(document))

        // A fade over 1 s of project is a third of the way up at 0.2–0.3 s; one over 1 s of the
        // file (half a second of project) would be most of the way up.
        val early = pcm.toneLevel(440.0, 200_000, 300_000)
        val full = pcm.toneLevel(440.0, 1_300_000, 1_700_000)
        assertAbove(0.2, full, "after the fade")
        assertTrue("early $early against $full", early > full * 0.2 && early < full * 0.55)
    }

    @Test
    fun crossLaneGapsAreSilent() {
        val low = TestMedia.toneAudio(context, hz = 440.0, seconds = 1.0, amplitude = 0.4)
        val high = TestMedia.toneAudio(context, hz = 880.0, seconds = 1.0, amplitude = 0.4)
        val muted = withRed().setClipVolume("c1", 0f, nowMillis = 2)
        val document = muted.copy(
            assets = muted.assets + low + high,
            timeline = Timeline(
                muted.timeline.tracks +
                    lane("a1", Clip("l", low.id, startUs = 0, sourceStartUs = 0, sourceEndUs = 1_000_000)) +
                    lane("a2", Clip("h", high.id, startUs = 1_000_000, sourceStartUs = 0, sourceEndUs = 1_000_000)),
            ),
        )

        val pcm = DeviceMedia.decodePcm(export(document))

        assertAbove(0.1, pcm.toneLevel(440.0, 200_000, 800_000), "the low tone in its second")
        assertBelow(0.02, pcm.toneLevel(440.0, 1_200_000, 1_800_000), "the low tone's lane after it")
        assertBelow(0.02, pcm.toneLevel(880.0, 200_000, 800_000), "the high tone's lane before it")
        assertAbove(0.1, pcm.toneLevel(880.0, 1_200_000, 1_800_000), "the high tone in its second")
    }

    @Test
    fun offlineClipKeepsLaterClipsInTime() {
        val gone = red.copy(id = "gone", uri = "content://com.example.gone/video/1", durationUs = 1_000_000)
        val clips = listOf(Clip("c0", gone.id, startUs = 0, sourceStartUs = 0, sourceEndUs = 1_000_000), DeviceMedia.wholeClip(red))
        val document = DeviceMedia.project(red, clips).let { it.copy(assets = it.assets + gone) }

        val file = DeviceMedia.export(context, checkNotNull(factory.build(document, offlineAssetIds = setOf("gone"))))

        assertEquals(3_000_000.0, DeviceMedia.durationUs(file).toDouble(), 100_000.0)
        assertEquals("black", DeviceMedia.frameAt(file, 500_000).colourAt(0.5f, 0.5f))
        assertEquals("red", DeviceMedia.frameAt(file, 2_000_000).colourAt(0.5f, 0.5f))
    }

    @Test
    fun extractedSoundKeepsItsLevel() {
        val blue = TestMedia.solidVideo(context, Color.BLUE, "blue")
        val document = DeviceMedia.project(blue, listOf(DeviceMedia.wholeClip(blue)))
        val extracted = document.extractAudio("c1", newId = "s1", newTrackId = { "a1" }, nowMillis = 2)
        assertEquals(0f, extracted.timeline.mainTrack!!.clips.single().volume)

        val before = DeviceMedia.decodePcm(export(document)).toneLevel(1_000.0, 200_000, 1_800_000)
        val after = DeviceMedia.decodePcm(export(extracted)).toneLevel(1_000.0, 200_000, 1_800_000)

        assertAbove(0.1, before, "the original")
        assertEquals(before, after, before * 0.2)
    }

    private fun withRed(): ProjectDocument = DeviceMedia.project(red, listOf(DeviceMedia.wholeClip(red)))

    private fun lane(id: String, clip: Clip) = Track(id = id, kind = TrackKind.AUDIO, clips = listOf(clip))

    private fun export(document: ProjectDocument): File =
        DeviceMedia.export(context, checkNotNull(factory.build(document, offlineAssetIds = emptySet())))

    private fun assertAbove(floor: Double, level: Double, what: String) = assertTrue("$what: $level", level > floor)

    private fun assertBelow(ceiling: Double, level: Double, what: String) = assertTrue("$what: $level", level < ceiling)}
