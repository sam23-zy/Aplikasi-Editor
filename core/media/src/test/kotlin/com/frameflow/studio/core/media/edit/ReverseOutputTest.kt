package com.frameflow.studio.core.media.edit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReverseOutputTest {
    private val anything: (Int, Int) -> Boolean = { _, _ -> true }
    private val upTo1080p: (Int, Int) -> Boolean = { w, h -> maxOf(w, h) <= 1920 && minOf(w, h) <= 1080 }

    @Test
    fun outputSize_keepsASupportedSize() {
        assertEquals(1920 to 1080, ReverseOutput.size(1920, 1080, anything))
        assertEquals(720 to 1280, ReverseOutput.size(720, 1280, upTo1080p))
    }

    @Test
    fun outputSize_fitsTheEncoder() {
        assertEquals(1920 to 1080, ReverseOutput.size(3840, 2160, upTo1080p))
        assertEquals(1080 to 1920, ReverseOutput.size(2160, 3840, upTo1080p))
    }

    @Test
    fun outputSize_neverOver4K() {
        assertEquals(3840 to 2160, ReverseOutput.size(7680, 4320, anything))
        assertEquals(2160 to 3840, ReverseOutput.size(4320, 7680, anything))
    }

    @Test
    fun outputSize_isEven() {
        val (w, h) = ReverseOutput.size(1001, 563, anything)!!
        assertTrue("$w×$h", w % 2 == 0 && h % 2 == 0 && w <= 1001 && h <= 563 && w >= 998 && h >= 560)
    }

    @Test
    fun outputSize_keepsTheShape() {
        val (w, h) = ReverseOutput.size(3000, 2000, { width, height -> width <= 1000 && height <= 1000 })!!
        assertEquals(1.5, w.toDouble() / h, 0.01)
        assertEquals(1000, w)
    }

    @Test
    fun outputSize_isNullWhenNothingFits() {
        assertNull(ReverseOutput.size(1920, 1080) { _, _ -> false })
        // Nothing down to an eighth: 1920×1080 needs at least 240×135.
        assertNull(ReverseOutput.size(1920, 1080) { w, _ -> w < 200 })
    }

    @Test
    fun bitrate_isAtLeastTheSources() {
        assertTrue(ReverseOutput.bitrate(trackBps = null, sizeBytes = 20_000_000, durationUs = 8_000_000, encoderMaxBps = 100_000_000) >= 20_000_000)
        assertEquals(12_000_000, ReverseOutput.bitrate(trackBps = 12_000_000, sizeBytes = 1, durationUs = 8_000_000, encoderMaxBps = 100_000_000))
    }

    @Test
    fun bitrate_isAtLeastTwoMegabits() {
        assertEquals(2_000_000, ReverseOutput.bitrate(trackBps = 300_000, sizeBytes = 0, durationUs = 0, encoderMaxBps = 100_000_000))
        assertEquals(2_000_000, ReverseOutput.bitrate(trackBps = null, sizeBytes = 0, durationUs = 0, encoderMaxBps = 100_000_000))
    }

    @Test
    fun bitrate_isHeldToTheEncoder() {
        assertEquals(12_000_000, ReverseOutput.bitrate(trackBps = 50_000_000, sizeBytes = 0, durationUs = 1, encoderMaxBps = 12_000_000))
        assertEquals(1_500_000, ReverseOutput.bitrate(trackBps = null, sizeBytes = 0, durationUs = 0, encoderMaxBps = 1_500_000))
    }
}
