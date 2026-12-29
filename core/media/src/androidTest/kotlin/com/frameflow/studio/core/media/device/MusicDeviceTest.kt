package com.frameflow.studio.core.media.device

import android.content.Context
import android.media.MediaFormat
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.media.analysis.AnalysisCache
import com.frameflow.studio.core.media.audio.DecodingMusicBeats
import com.frameflow.studio.core.media.audio.SynthMusicLibrary
import com.frameflow.studio.core.media.files.MediaLocator
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The built-in music rendered and encoded by the phone, and the beat found in a real file. */
@RunWith(AndroidJUnit4::class)
class MusicDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dirs = DeviceMedia.directories(context).copy(analysis = File(context.cacheDir, "beats-device-test"))
    private val library = SynthMusicLibrary(dirs, Dispatchers.IO)
    private val beats = DecodingMusicBeats(context, AnalysisCache(dirs), Dispatchers.IO)
    private val track = MusicTrack.OPEN_ROAD

    @After
    fun clearBeats() {
        dirs.analysis.deleteRecursively()
    }

    @Test
    fun libraryRendersAPlayableTrack() {
        val file = runBlocking { library.ensure(track) }

        assertTrue(runBlocking { library.isReady(track) })
        val format = DeviceMedia.trackFormat(file, "audio/")
        assertEquals(MediaFormat.MIMETYPE_AUDIO_AAC, format.getString(MediaFormat.KEY_MIME))
        assertEquals(48_000, format.getInteger(MediaFormat.KEY_SAMPLE_RATE))
        assertEquals(2, format.getInteger(MediaFormat.KEY_CHANNEL_COUNT))
        val overUs = format.getLong(MediaFormat.KEY_DURATION) - track.durationUs
        assertTrue("The file is $overUs µs longer than the track", overUs in -50_000..DeviceMedia.AAC_PADDING_US)
        assertTrue("about 192 kbit/s: ${file.length()} bytes", file.length() in 1_500_000L..3_500_000L)
        assertTrue(DeviceMedia.audioRms(file) > 0.03)
        assertTrue(library.sizeBytes() >= file.length())

        // Made once: asking again keeps the file.
        val stamped = 1_000_000_000_000L
        assertTrue(file.setLastModified(stamped))
        runBlocking { library.ensure(track) }
        assertEquals(stamped, file.lastModified())
    }

    @Test
    fun musicBeatsFindTheLibraryTempo() {
        val file = runBlocking { library.ensure(track) }
        val asset = library.asset(track, "m1", nowMillis = 1).copy(uri = Uri.fromFile(file).toString(), sizeBytes = file.length())

        val grid = checkNotNull(runBlocking { beats.grid(asset) }) { "no beat grid" }

        assertEquals("tempo", 104.0, grid.bpm, 104 * 0.02)
        assertFalse("confidence ${grid.confidence}", grid.isWeak)
        assertTrue("cached", dirs.analysis.list().orEmpty().any { it.startsWith("beats-") })
        assertEquals(grid, runBlocking { beats.grid(asset) })
    }

    @Test
    fun musicBeatsOfAMissingFileIsNull() {
        val gone = library.asset(track, "m1", nowMillis = 1).copy(uri = Uri.fromFile(File(context.cacheDir, "no-such-song.m4a")).toString())

        assertNull(runBlocking { beats.grid(gone) })
    }

    @Test
    fun locatorResolvesMusic() {
        val file = runBlocking { library.ensure(track) }

        val uri = MediaLocator(dirs).uriOf(library.asset(track, "m1", nowMillis = 1), "any-project")

        assertEquals(Uri.fromFile(file).toString(), uri)
        assertTrue(File(checkNotNull(Uri.parse(uri).path)).isFile)
    }
}
