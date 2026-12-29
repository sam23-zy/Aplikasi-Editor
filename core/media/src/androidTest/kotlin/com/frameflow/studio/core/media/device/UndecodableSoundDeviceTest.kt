package com.frameflow.studio.core.media.device

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.media.probe.AndroidMediaProbe
import com.frameflow.studio.core.media.probe.DeviceAudioDecoders
import com.frameflow.studio.core.media.probe.UnsupportedSoundFormatException
import com.frameflow.studio.core.model.MediaKind
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** A sound in AC-3 is refused naming its format on a phone without that decoder, and read on one with it. */
@RunWith(AndroidJUnit4::class)
class UndecodableSoundDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val probe = AndroidMediaProbe(context, IdGenerator { "ac3" }, Clock.System, Dispatchers.IO)

    @Test
    fun ac3SoundIsRefusedWhereNoDecoderExists() {
        val file = File(context.cacheDir, FIXTURE)
        InstrumentationRegistry.getInstrumentation().context.assets.open(FIXTURE).use { input ->
            file.outputStream().use(input::copyTo)
        }
        val sounds = audioFormats(file)

        val result = runBlocking { probe.probe(Uri.fromFile(file).toString()) }

        val failure = result.exceptionOrNull()
        when {
            sounds.isEmpty() -> {
                Log.w(TAG, "ac3: the extractor finds no sound track; the probe refused it with $failure")
                assertTrue("a file whose sound the phone cannot see is refused", result.isFailure)
            }
            sounds.any(DeviceAudioDecoders()::canDecode) -> {
                Log.w(TAG, "ac3: this phone has a decoder")
                assertEquals(MediaKind.AUDIO, result.getOrThrow().kind)
            }
            else -> {
                Log.w(TAG, "ac3: no decoder, refused with $failure")
                assertTrue("refused as a format no decoder plays: $failure", failure is UnsupportedSoundFormatException)
                assertEquals("AC-3", (failure as UnsupportedSoundFormatException).formatName)
            }
        }
    }

    private fun audioFormats(file: File): List<MediaFormat> {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.absolutePath)
            (0 until extractor.trackCount)
                .map(extractor::getTrackFormat)
                .filter { it.getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/") }
        } finally {
            extractor.release()
        }
    }

    private companion object {
        const val FIXTURE = "ac3-sound.mp4"
        const val TAG = "FfDiag"
    }
}
