package com.frameflow.studio.core.media.device

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.media.device.DeviceMedia.colourAt
import com.frameflow.studio.core.media.edit.MediaCodecReverser
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.media.probe.AndroidMediaProbe
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.OwnedMedia
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Reverses real videos with the app's engine and reads back the copies: their pictures, sound,
 * length and orientation. The source is red, green, blue then white for half a second each, with
 * a rising tone.
 */
@RunWith(AndroidJUnit4::class)
class ReverseDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val directories = DeviceMedia.directories(context)
    private val probe = AndroidMediaProbe(context, IdGenerator { "probed" }, Clock.System, Dispatchers.IO)
    private val reverser = MediaCodecReverser(context, MediaLocator(directories), probe, Dispatchers.IO)
    private val steps by lazy { TestMedia.stepsVideo(context) }

    /** A reverse takes seconds; one that never ends shows where it waits (CI runs 101 and 106, API 26). */
    @get:Rule
    val hangGuard = HangGuard(limitSeconds = 90)

    @Before
    fun startWithNoCopies() {
        mediaDir().deleteRecursively()
    }

    @Test
    fun firstFrameIsTheSourcesLast() {
        val file = fileOf(reverse(steps))

        assertEquals("white", DeviceMedia.frameAt(file, 100_000).colourAt(0.5f, 0.5f))
        assertEquals("red", DeviceMedia.frameAt(file, 1_900_000).colourAt(0.5f, 0.5f))
    }

    @Test
    fun soundIsReversed() {
        val pcm = DeviceMedia.decodePcm(fileOf(reverse(steps)))

        val first = TONES.maxBy { pcm.toneLevel(it, 50_000, 450_000) }
        val last = TONES.maxBy { pcm.toneLevel(it, 1_550_000, 1_950_000) }
        assertEquals(880.0, first, 0.0)
        assertEquals(440.0, last, 0.0)
    }

    @Test
    fun lengthIsKept() {
        val copy = reverse(steps)

        val length = DeviceMedia.durationUs(fileOf(copy))
        assertTrue("the copy lasts $length µs", abs(length - 2_000_000) <= 50_000)
    }

    @Test
    fun aTrimmedRangeIsReversed() {
        val copy = runBlocking { reverser.reverse(PROJECT, steps, 500_000, 1_500_000, "trimmed") {} }

        val file = fileOf(copy)
        assertEquals("blue", DeviceMedia.frameAt(file, 100_000).colourAt(0.5f, 0.5f))
        assertEquals("green", DeviceMedia.frameAt(file, 900_000).colourAt(0.5f, 0.5f))
        val length = DeviceMedia.durationUs(file)
        assertTrue("the copy lasts $length µs", abs(length - 1_000_000) <= 50_000)
    }

    @Test
    fun sidewaysSourceKeepsItsOrientation() {
        val sideways = TestMedia.sideways(context, steps)

        val copy = reverse(sideways)

        assertEquals(90, copy.rotationDegrees)
        assertEquals(TestMedia.WIDTH to TestMedia.HEIGHT, copy.width to copy.height)
    }

    @Test
    fun sourceWithoutSoundGivesNoSoundTrack() {
        val copy = reverse(TestMedia.silent(context, steps))

        assertFalse(copy.hasAudio)
        assertEquals(0, tracksOf(fileOf(copy)).count { it.startsWith("audio/") })
        assertEquals(1, tracksOf(fileOf(copy)).count { it.startsWith("video/") })
    }

    @Test
    fun cancelLeavesNoFile() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val work = async(Dispatchers.Default) {
            reverser.reverse(PROJECT, steps, 0, steps.durationUs, "cancelled") { started.complete(Unit) }
        }
        started.await()
        work.cancel()
        val cancelled = runCatching { work.await() }.exceptionOrNull()

        assertTrue("the reverse ended with $cancelled", cancelled is CancellationException)
        val left = mediaDir().list().orEmpty().toList()
        assertTrue("left behind: $left", left.none { it.startsWith("reverse-") })
    }

    @Test
    fun aSecondReverseReusesTheCopy() {
        val first = reverse(steps)
        var progressed = false

        val second = runBlocking { reverser.reverse(PROJECT, steps, 0, steps.durationUs, "again") { progressed = true } }

        assertFalse(progressed)
        assertEquals(first.uri, second.uri)
        assertEquals("again", second.id)
    }

    private fun reverse(asset: MediaAsset): MediaAsset = runBlocking { reverser.reverse(PROJECT, asset, 0, asset.durationUs, "copy") {} }

    private fun fileOf(copy: MediaAsset): File = File(mediaDir(), checkNotNull(OwnedMedia.projectFileName(copy.uri)) { copy.uri })

    private fun mediaDir() = File(File(directories.projects, PROJECT), "media")

    private fun tracksOf(file: File): List<String> {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.path)
            return (0 until extractor.trackCount).map { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty() }
        } finally {
            extractor.release()
        }
    }

    private companion object {
        const val PROJECT = "reverse-device-test"
        val TONES = listOf(440.0, 550.0, 660.0, 880.0)
    }
}
