package com.frameflow.studio.core.media.device

import android.Manifest
import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.media.audio.AacFileWriter
import com.frameflow.studio.core.media.audio.AndroidVoiceRecorder
import com.frameflow.studio.core.media.audio.RecordingEnd
import com.frameflow.studio.core.media.audio.RecordingException
import com.frameflow.studio.core.media.probe.AndroidMediaProbe
import com.frameflow.studio.core.model.MediaKind
import java.io.File
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNoException
import org.junit.Test
import org.junit.runner.RunWith

/** The voice recorder's encoder and muxer, fed synthetic sound, and the recorder on the emulator's microphone. */
@RunWith(AndroidJUnit4::class)
class RecorderDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val probe = AndroidMediaProbe(context, IdGenerator { "voice" }, Clock.System, Dispatchers.IO)

    @Test
    fun aacWriterMakesAPlayableFile() {
        val file = File(context.cacheDir, "writer-tone.m4a").apply { delete() }
        val writer = AacFileWriter(file)
        val tone = ShortArray(96_000) { (0.5 * 32_767 * sin(2 * PI * 1_000 * it / 48_000)).roundToInt().toShort() }
        // In blocks of 20 ms, as the recorder hands them over.
        for (start in tone.indices step 960) writer.write(tone.copyOfRange(start, start + 960), 960)

        val durationUs = writer.finish()

        assertEquals(2_000_000L, durationUs)
        val probed = runBlocking { probe.probe(Uri.fromFile(file).toString()) }.getOrThrow()
        assertEquals(MediaKind.AUDIO, probed.kind)
        val overUs = probed.durationUs - 2_000_000L
        assertTrue("The file is $overUs µs longer than its sound", overUs in -50_000..DeviceMedia.AAC_PADDING_US)
        val level = DeviceMedia.decodePcm(file).toneLevel(1_000.0, 500_000, 1_500_000)
        assertTrue("the tone came back at $level", level > 0.2)
    }

    @Test
    fun abortLeavesNoFile() {
        val file = File(context.cacheDir, "writer-aborted.m4a").apply { delete() }
        val writer = AacFileWriter(file)
        writer.write(ShortArray(24_000) { (it % 100 * 300).toShort() }, 24_000)

        writer.abort()

        assertFalse(file.exists())
    }

    @Test
    fun startFailureIsReportedAndLeavesNoFile() {
        // A path under a file, so nothing can be written there.
        val blocker = File(context.cacheDir, "recorder-not-a-folder").apply { writeText("x") }
        val output = File(blocker, "voice.m4a")

        assertThrows(RecordingException::class.java) { AndroidVoiceRecorder(context).start(output, reduceNoise = false) }

        assertFalse(output.exists())
    }

    @Test
    fun recordingFromTheMicrophoneMakesAPlayableFile() {
        // pm grant works on every level; UiAutomation.grantRuntimePermission came in Android 9.
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("pm grant ${context.packageName} ${Manifest.permission.RECORD_AUDIO}")
            .let { ParcelFileDescriptor.AutoCloseInputStream(it).use { output -> output.readBytes() } }
        val recorder = AndroidVoiceRecorder(context)
        val output = File(context.cacheDir, "recorder-voice.m4a").apply { delete() }
        val session = try {
            recorder.start(output, reduceNoise = recorder.canReduceNoise)
        } catch (e: RecordingException) {
            assumeNoException("This emulator has no microphone", e)
            return
        }

        SystemClock.sleep(1_500)
        assertTrue("nothing was counted", session.elapsedUs.value > 500_000)
        val recorded = runBlocking { session.stop() }

        assertEquals(RecordingEnd.STOPPED, session.ended.value)
        assertNotNull(recorded)
        assertEquals(output, recorded!!.file)
        assertEquals(1_500_000.0, recorded.durationUs.toDouble(), 500_000.0)
        val probed = runBlocking { probe.probe(Uri.fromFile(output).toString()) }.getOrThrow()
        assertEquals(MediaKind.AUDIO, probed.kind)
        assertEquals(recorded.durationUs.toDouble(), probed.durationUs.toDouble(), 100_000.0)
    }
}
