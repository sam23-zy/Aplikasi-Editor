package com.frameflow.studio.core.media.audio

import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WaveformTest {
    @Test
    fun peaksAreTheMaxPerWindow() {
        // 100 frames a second at 50 peaks a second: two frames to a window, and a last half window.
        val pcm = shortArrayOf(0, 8_192, -16_384, 100, 32_767, 0, -32_768)

        val peaks = peaksOf(pcm, sampleRate = 100, channels = 1)

        assertEquals(listOf(64, 128, 255, 255), peaks.levels())
    }

    @Test
    fun stereoIsMixedByTheLouderChannel() {
        val pcm = shortArrayOf(1_000, -8_192, 0, 100, 16_384, 0, 5, 5)

        val peaks = peaksOf(pcm, sampleRate = 100, channels = 2)

        assertEquals(listOf(64, 128), peaks.levels())
    }

    @Test
    fun aHalfScaleToneGivesPeaksNearHalf() {
        val pcm = ShortArray(48_000) { (0.5 * 32_767 * sin(2 * PI * 440 * it / 48_000)).roundToInt().toShort() }

        val peaks = peaksOf(pcm, sampleRate = 48_000, channels = 1)

        assertEquals(50, peaks.size)
        assertTrue(peaks.levels().toString(), peaks.levels().all { it in 125..128 })
    }

    @Test
    fun aWaveformReadsTheWindowOfATime() {
        val waveform = Waveform(byteArrayOf(0, 255.toByte(), 128.toByte()))

        assertEquals(60_000L, waveform.durationUs)
        assertEquals(0f, waveform.levelAt(10_000), 0f)
        assertEquals(1f, waveform.levelAt(20_000), 0f)
        assertEquals(128 / 255f, waveform.levelAt(59_999), 1e-6f)
        assertEquals(0f, waveform.levelAt(60_000), 0f)
        assertEquals(0f, waveform.levelAt(-1), 0f)
    }

    private fun ByteArray.levels(): List<Int> = map { it.toInt() and 0xFF }
}
