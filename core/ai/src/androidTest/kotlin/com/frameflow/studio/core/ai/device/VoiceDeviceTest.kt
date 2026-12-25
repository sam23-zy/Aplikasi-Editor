package com.frameflow.studio.core.ai.device

import android.content.Context
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.engine.VoiceRequest
import com.frameflow.studio.core.ai.voice.AndroidVoiceMaker
import com.frameflow.studio.core.ai.voice.VoiceChoice
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.media.files.MediaDirectories
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.media.probe.AndroidMediaProbe
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.abs
import kotlin.math.log10
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The phone's own offline voice writing a WAV. Skipped, with the reason logged, where it has none. */
@RunWith(AndroidJUnit4::class)
class VoiceDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val root = File(context.cacheDir, "voice-device-test")
    private var next = 0
    private val maker = AndroidVoiceMaker(
        context,
        MediaLocator(
            MediaDirectories(File(root, "projects"), File(root, "sounds"), File(root, "fonts"), File(root, "waveforms"), File(root, "analysis"), File(root, "music"), File(root, "art"), File(root, "templates"), File(root, "placeholders")),
        ),
        AndroidMediaProbe(context, IdGenerator { "probe${++next}" }, Clock.System, Dispatchers.IO),
        Dispatchers.IO,
        IdGenerator { "voice${++next}" },
    )

    @After
    fun clear() {
        maker.release()
        root.deleteRecursively()
    }

    @Test
    fun writesASpokenWav() = runBlocking {
        val list = maker.voices()
        Log.w("FfDiag", "voices: engine ${list.engineName}, ${list.voices.size} offline: ${list.voices.take(12).map { it.languageTag }}")
        val voice = VoiceChoice.default(list.voices, appLanguage = "en", phone = Locale.getDefault())
        if (voice == null) {
            Log.w("FfDiag", "voice skipped: no offline voice")
            assumeTrue("no offline voice", false)
            return@runBlocking
        }
        val wav = File(root.apply { mkdirs() }, "spoken.wav")

        assertTrue(maker.toFile(VoiceRequest("Testing one two three", voice.id), wav))

        val sound = Wav.read(wav)
        Log.w("FfDiag", "voice ${voice.languageTag}: ${sound.sampleRate} Hz, ${sound.channels} ch, ${sound.seconds} s, peak ${sound.peakDbfs} dBFS")
        assertEquals(16, sound.bits)
        assertTrue("${sound.seconds} s", sound.seconds > 0.3)
        assertTrue("${sound.peakDbfs} dBFS", sound.peakDbfs > -40.0)
    }

    /** The format and loudest sample of a 16-bit PCM WAV, read chunk by chunk. */
    private class Wav(val sampleRate: Int, val channels: Int, val bits: Int, val seconds: Double, val peakDbfs: Double) {
        companion object {
            fun read(file: File): Wav {
                val bytes = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
                fun tag(at: Int) = String(ByteArray(4) { bytes.get(at + it) }, Charsets.US_ASCII)
                check(tag(0) == "RIFF" && tag(8) == "WAVE") { "Not a WAV" }
                var at = 12
                var rate = 0
                var channels = 0
                var bits = 0
                while (at + 8 <= bytes.limit()) {
                    val id = tag(at)
                    val size = bytes.getInt(at + 4)
                    val body = at + 8
                    if (id == "fmt ") {
                        check(bytes.getShort(body).toInt() == 1) { "Not PCM" }
                        channels = bytes.getShort(body + 2).toInt()
                        rate = bytes.getInt(body + 4)
                        bits = bytes.getShort(body + 14).toInt()
                    } else if (id == "data") {
                        check(rate > 0 && channels > 0 && bits == 16) { "No PCM format before the sound" }
                        // A writer that never filled the size in leaves 0 or more than is there.
                        val length = if (size <= 0 || body + size > bytes.limit()) bytes.limit() - body else size
                        var peak = 0
                        for (i in 0 until length / 2) peak = maxOf(peak, abs(bytes.getShort(body + 2 * i).toInt()))
                        val seconds = length / 2.0 / channels / rate
                        val dbfs = if (peak == 0) Double.NEGATIVE_INFINITY else 20 * log10(peak / 32768.0)
                        return Wav(rate, channels, bits, seconds, dbfs)
                    }
                    at = body + size + (size and 1)
                }
                error("No sound in the WAV")
            }
        }
    }
}
