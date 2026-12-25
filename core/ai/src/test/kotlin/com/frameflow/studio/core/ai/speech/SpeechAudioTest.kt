package com.frameflow.studio.core.ai.speech

import com.frameflow.studio.core.media.audio.PcmDecoder
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SpeechAudioTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val pcm = TonePcm()
    private val audio = SpeechAudio(pcm, windowUs = 1_000_000)

    private fun samplesIn(file: File): Int = ByteBuffer.wrap(file.readBytes(), 40, 4).order(ByteOrder.LITTLE_ENDIAN).int / 2

    @Test
    fun aLongRangeIsCutIntoWindows() = runTest {
        val progress = mutableListOf<Float>()

        val windows = audio.windows("tone", 3_000_000, 5_500_000, folder.root) { progress += it }!!

        assertEquals(listOf(0L, 1_000_000L, 2_000_000L), windows.map { it.startUs })
        assertEquals(listOf(16_000, 16_000, 8_000), windows.map { samplesIn(it.file) })
        assertEquals(listOf(Triple("tone", 3_000_000L, 5_500_000L)), pcm.asked)
        assertEquals(1f, progress.last(), 1e-3f)
        assertEquals(windows.map { it.file.name }.toSet(), folder.root.list()!!.toSet())
    }

    @Test
    fun windowsAre16kMonoWavs() = runTest {
        val wav = audio.windows("tone", 0, 500_000, folder.root) {}!!.single().file
        val header = ByteBuffer.wrap(wav.readBytes()).order(ByteOrder.LITTLE_ENDIAN)

        assertEquals("RIFF", String(wav.readBytes(), 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(wav.readBytes(), 8, 4, Charsets.US_ASCII))
        assertEquals(1, header.getShort(20).toInt()) // PCM
        assertEquals(1, header.getShort(22).toInt()) // mono
        assertEquals(16_000, header.getInt(24))
        assertEquals(16, header.getShort(34).toInt())
        assertEquals(8_000, samplesIn(wav))
        assertEquals(wav.length() - 8, header.getInt(4).toLong())
        // The 1 kHz tone is still there, at about the same loudness.
        val peak = (0 until 8_000).maxOf { kotlin.math.abs(header.getShort(44 + 2 * it).toInt()) }
        assertTrue(peak in 8_000..12_000, "peak $peak")
    }

    @Test
    fun unreadableSoundGivesNull() = runTest {
        pcm.readable = false

        assertNull(audio.windows("tone", 0, 2_500_000, folder.root) {})
        assertTrue(folder.root.list()!!.isEmpty())
    }
}

/** A 1 kHz tone at a third of full scale, 48 kHz stereo, handed over 4 800 frames at a time. */
internal class TonePcm : PcmSource {
    var readable = true
    val asked = mutableListOf<Triple<String, Long, Long>>()

    override suspend fun decode(uri: String, fromUs: Long, toUs: Long, sink: PcmDecoder.Sink): Boolean {
        asked += Triple(uri, fromUs, toUs)
        if (!readable) return false
        val frames = ((toUs - fromUs) * 48_000 / 1_000_000).toInt()
        var done = 0
        while (done < frames) {
            val count = minOf(4_800, frames - done)
            val block = ShortArray(count * 2) { i ->
                val frame = done + i / 2
                (10_000 * sin(2 * PI * 1_000 * frame / 48_000.0)).roundToInt().toShort()
            }
            sink.accept(block, block.size, 48_000, 2)
            done += count
        }
        return true
    }
}
