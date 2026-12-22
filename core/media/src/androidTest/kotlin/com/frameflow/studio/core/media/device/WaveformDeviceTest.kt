package com.frameflow.studio.core.media.device

import android.content.Context
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.media.audio.Waveform
import com.frameflow.studio.core.media.audio.WaveformCache
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Waveforms decoded from real files by the phone's decoders. */
@RunWith(AndroidJUnit4::class)
class WaveformDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dirs = DeviceMedia.directories(context)

    @Before
    fun clearTheDiskCache() {
        dirs.waveforms.deleteRecursively()
    }

    @Test
    fun waveform_ofAToneIsFlatAtItsLevel() {
        val tone = TestMedia.toneAudio(context, hz = 440.0, seconds = 2.0, amplitude = 0.5)

        val waveform = checkNotNull(runBlocking { newCache().waveform(tone, PROJECT) })

        assertEquals(Waveform.PEAKS_PER_SECOND, waveform.peaksPerSecond)
        assertEquals(100.0, waveform.peaks.size.toDouble(), 2.0)
        val inside = waveform.levels().drop(1).dropLast(1)
        assertTrue(inside.toString(), inside.all { it in 120..132 })
    }

    @Test
    fun waveform_ofAVideoUsesItsSound() {
        val video = TestMedia.solidVideo(context, Color.RED, "red")

        val waveform = checkNotNull(runBlocking { newCache().waveform(video, PROJECT) })

        assertEquals(video.durationUs / 20_000.0, waveform.peaks.size.toDouble(), 3.0)
        // The half-scale tone, through the video's AAC.
        val inside = waveform.levels().drop(2).dropLast(2)
        assertTrue(inside.toString(), inside.all { it in 100..155 })
    }

    @Test
    fun waveform_ofUndecodableFileIsNull() {
        val text = File(context.cacheDir, "waveform-not-a-sound.mp3").apply { writeText("This is not a sound.") }
        val empty = File(context.cacheDir, "waveform-empty.mp3").apply { writeBytes(ByteArray(0)) }
        val picture = TestMedia.twoColourPicture(context)

        for (uri in listOf(Uri.fromFile(text).toString(), Uri.fromFile(empty).toString(), picture.uri)) {
            val asset = MediaAsset(id = "x", uri = uri, kind = MediaKind.AUDIO, displayName = "x.mp3", durationUs = 1_000_000)
            assertNull(uri, runBlocking { newCache().waveform(asset, PROJECT) })
        }
    }

    @Test
    fun waveform_isCachedOnDisk() {
        val tone = TestMedia.toneAudio(context, hz = 440.0, seconds = 1.0, amplitude = 0.5)
        val copy = File(context.cacheDir, "waveform-disk-test.wav")
        File(checkNotNull(Uri.parse(tone.uri).path)).copyTo(copy, overwrite = true)
        val asset = tone.copy(id = "disk", uri = Uri.fromFile(copy).toString())

        val first = checkNotNull(runBlocking { newCache().waveform(asset, PROJECT) })
        val files = dirs.waveforms.listFiles { file -> file.name.endsWith(".peaks") }.orEmpty()
        assertEquals(1, files.size)
        // With the media gone and a cache with nothing in memory, the disk still has it.
        copy.delete()
        val again = runBlocking { newCache().waveform(asset, PROJECT) }

        assertNotNull(again)
        assertArrayEquals(first.peaks, again!!.peaks)
    }

    private fun newCache() = WaveformCache(context, dirs, MediaLocator(dirs), Dispatchers.IO)

    private fun Waveform.levels(): List<Int> = peaks.map { it.toInt() and 0xFF }

    private companion object {
        const val PROJECT = "waveform-test"
    }
}
