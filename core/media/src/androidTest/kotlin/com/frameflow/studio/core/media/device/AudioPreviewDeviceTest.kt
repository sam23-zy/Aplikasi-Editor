package com.frameflow.studio.core.media.device

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.frameflow.studio.core.media.audio.AudioPreview
import com.frameflow.studio.core.media.audio.ExoAudioPreview
import com.frameflow.studio.core.media.audio.WavWriter
import java.io.File
import kotlin.math.PI
import kotlin.math.sin
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The music picker's preview, playing real files through ExoPlayer. */
@RunWith(AndroidJUnit4::class)
class AudioPreviewDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private var preview: AudioPreview? = null

    @After
    fun tearDown() {
        instrumentation.runOnMainSync { preview?.release() }
    }

    @Test
    fun aPreviewPlaysOnceToItsEnd() {
        val uri = tone("preview-tone.wav", seconds = 1.0)
        val started = SystemClock.elapsedRealtime()
        instrumentation.runOnMainSync { preview = ExoAudioPreview(context).apply { play(uri) } }
        val preview = checkNotNull(preview)

        val endedAt = waitUntilNothingPlays(preview, timeoutMs = 6_000)

        assertNull("the preview did not end", preview.playing.value)
        // It played the second through rather than failing at once.
        assertTrue("it ended after ${endedAt - started} ms", endedAt - started >= 800)
    }

    @Test
    fun stoppingEndsThePreview() {
        val uri = tone("preview-long.wav", seconds = 5.0)
        instrumentation.runOnMainSync { preview = ExoAudioPreview(context).apply { play(uri) } }
        val preview = checkNotNull(preview)
        SystemClock.sleep(300)
        assertEquals(uri, preview.playing.value)

        instrumentation.runOnMainSync { preview.stop() }

        assertNull(preview.playing.value)
    }

    @Test
    fun aFileThatCannotPlayEndsThePreview() {
        val file = File(context.cacheDir, "preview-not-sound.mp3").apply { writeText("not a sound") }
        instrumentation.runOnMainSync { preview = ExoAudioPreview(context).apply { play(Uri.fromFile(file).toString()) } }
        val preview = checkNotNull(preview)

        waitUntilNothingPlays(preview, timeoutMs = 4_000)

        assertNull(preview.playing.value)
    }

    private fun waitUntilNothingPlays(preview: AudioPreview, timeoutMs: Long): Long {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (preview.playing.value != null && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(20)
        return SystemClock.elapsedRealtime()
    }

    /** A 440 Hz tone of [seconds], written as a WAV file. */
    private fun tone(name: String, seconds: Double): String {
        val rate = 48_000
        val pcm = ShortArray((rate * seconds).toInt()) { i -> (sin(2 * PI * 440 * i / rate) * 12_000).toInt().toShort() }
        val file = File(context.cacheDir, name)
        WavWriter.write(file, pcm, rate)
        return Uri.fromFile(file).toString()
    }
}
