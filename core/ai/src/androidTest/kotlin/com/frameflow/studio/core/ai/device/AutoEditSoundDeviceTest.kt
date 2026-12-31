package com.frameflow.studio.core.ai.device

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.autoedit.ClipSoundWriter
import com.frameflow.studio.core.ai.autoedit.RunInputWriter
import com.frameflow.studio.core.ai.cloud.EditRequestBody
import com.frameflow.studio.core.ai.cloud.GeminiEditClient
import com.frameflow.studio.core.autoedit.ai.EditChoices
import com.frameflow.studio.core.autoedit.ai.EditClips
import com.frameflow.studio.core.autoedit.ai.EditPrompt
import com.frameflow.studio.core.autoedit.ai.MediaKey
import com.frameflow.studio.core.autoedit.ai.PromptInput
import com.frameflow.studio.core.autoedit.plan.PlanItem
import com.frameflow.studio.core.media.analysis.FrameSampler
import com.frameflow.studio.core.media.audio.AacFileWriter
import com.frameflow.studio.core.media.audio.PcmDecoder
import com.frameflow.studio.core.media.autoedit.PictureWriter
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import java.io.File
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The sound AI Auto Edit sends: a clip's sound as mono 16 kHz AAC in ADTS frames, made on the phone. */
@RunWith(AndroidJUnit4::class)
class AutoEditSoundDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dir = File(context.cacheDir, "auto-edit-sound-device-test")

    @After
    fun clear() {
        dir.deleteRecursively()
    }

    @Test
    fun soundIsEncodedAsAdtsAndDecodesBackToTheRightLength() {
        val clip = toneClip()
        val target = File(dir, "c1.aac")

        assertTrue(runBlocking { ClipSoundWriter(context, Dispatchers.IO).write(clip, target) })

        val bytes = target.readBytes()
        assertEquals(0xFF to 0xF1, (bytes[0].toInt() and 0xFF) to (bytes[1].toInt() and 0xFF))
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(target.path)
            val format = extractor.getTrackFormat(0)
            assertEquals("audio/mp4a-latm", format.getString(MediaFormat.KEY_MIME))
            assertEquals(16_000, format.getInteger(MediaFormat.KEY_SAMPLE_RATE))
            assertEquals(1, format.getInteger(MediaFormat.KEY_CHANNEL_COUNT))
        } finally {
            extractor.release()
        }
        var frames = 0L
        var rate = 0
        val result = runBlocking {
            PcmDecoder(context).decode(Uri.fromFile(target)) { _, count, sampleRate, channels ->
                frames += count / channels
                rate = sampleRate
            }
        }
        assertEquals(PcmDecoder.Result.DECODED, result)
        val overUs = frames * 1_000_000 / rate - CLIP_US
        // Each AAC encoder adds priming before the sound and pads its last frame, and not every decoder
        // takes them off: the tone's own, under three 1,024-sample frames at 44.1 kHz, and the 16 kHz
        // file's, which ADTS cannot mark at all, under three 64 ms frames.
        assertTrue("decoded $overUs µs past the clip's sound", overUs in -50_000..AAC_FRAMES_US)
        // 24 kbit/s is 6,000 bytes in two seconds.
        assertTrue("about 24 kbit/s: ${bytes.size} bytes", bytes.size in 2_000..12_000)
    }

    @Test
    fun aRunsInputsAreNamedCountedAndTheUnreadableListed() {
        val photo = photoClip()
        val tone = toneClip()
        val gone = MediaAsset("gone", Uri.fromFile(File(dir, "gone.mp4")).toString(), MediaKind.VIDEO, "gone.mp4", durationUs = CLIP_US, hasAudio = true)
        val clips = EditClips.of(listOf(photo, tone, gone).map { PlanItem(it, null) })
        val folder = File(dir, "run").apply { mkdirs() }
        val progress = mutableListOf<Pair<Int, Int>>()
        val writer = RunInputWriter(PictureWriter(context, FrameSampler(context), Dispatchers.IO), ClipSoundWriter(context, Dispatchers.IO))

        val started = SystemClock.elapsedRealtime()
        val written = runBlocking {
            writer.write(clips, listOf(MediaKey(1, null), MediaKey(2, 500_000), MediaKey(3, 500_000)), setOf(2, 3), side = 384, folder) { done, total ->
                progress += done to total
            }
        }
        val preparedMs = SystemClock.elapsedRealtime() - started
        val input = PromptInput(
            clips = clips,
            pictures = written.files.keys.filter { !it.sound },
            sound = written.files.keys.filter { it.sound }.map { it.clip }.toSet(),
            choices = EditChoices(),
            personMusic = null,
            appLanguage = "English",
            previous = null,
        )
        val body = EditRequestBody(EditPrompt.build(input), written.files, 0.9f, 1, GeminiEditClient.MAX_OUTPUT_TOKENS) { _, _ -> }
        // An emulator figure for the decisions file: counts, bytes and milliseconds only.
        Log.w(
            "FfDiag",
            "auto edit request: ${body.contentLength()} B for ${input.pictures.size} picture (${written.pictureBytes} B) and " +
                "${input.sound.size} sound of ${CLIP_US / 1_000} ms (${written.soundBytes} B), prepared in $preparedMs ms",
        )

        assertEquals(
            mapOf(MediaKey(1, null) to File(folder, "c1-photo.jpg"), MediaKey(2, null, sound = true) to File(folder, "c2.aac")),
            written.files,
        )
        // The tone has no picture to give, and the missing clip neither picture nor sound.
        assertEquals(setOf(MediaKey(2, 500_000), MediaKey(3, 500_000), MediaKey(3, null, sound = true)), written.missing)
        assertEquals(File(folder, "c1-photo.jpg").length(), written.pictureBytes)
        assertEquals(File(folder, "c2.aac").length(), written.soundBytes)
        assertTrue(written.pictureBytes > 0 && written.soundBytes > 0)
        assertEquals((1..5).map { it to 5 }, progress)
        assertEquals(setOf("c1-photo.jpg", "c2.aac"), folder.list()!!.toSet())
    }

    /** Two seconds of a 1 kHz tone as 44.1 kHz stereo AAC, the way a phone's video carries its sound. */
    private fun toneClip(): MediaAsset {
        val file = File(dir.apply { mkdirs() }, "tone.m4a")
        if (!file.isFile) {
            val writer = AacFileWriter(file, sampleRate = 44_100, channels = 2)
            val frames = (CLIP_US * 44_100 / 1_000_000).toInt()
            val pcm = ShortArray(frames * 2) { i -> (0.5 * 32_767 * sin(2 * PI * 1_000 * (i / 2) / 44_100)).roundToInt().toShort() }
            // In blocks of 20 ms.
            for (start in pcm.indices step 1_764) writer.write(pcm.copyOfRange(start, minOf(start + 1_764, pcm.size)), minOf(1_764, pcm.size - start))
            writer.finish()
        }
        return MediaAsset("tone", Uri.fromFile(file).toString(), MediaKind.VIDEO, "tone.m4a", durationUs = CLIP_US, hasAudio = true)
    }

    private fun photoClip(): MediaAsset {
        val file = File(dir.apply { mkdirs() }, "photo.png")
        val bitmap = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF3366CC.toInt()) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return MediaAsset("photo", Uri.fromFile(file).toString(), MediaKind.IMAGE, "photo.png", width = 64, height = 48)
    }

    private companion object {
        const val CLIP_US = 2_000_000L
        const val AAC_FRAMES_US = 3 * 64_000L + 3 * 1_024 * 1_000_000L / 44_100
    }
}
