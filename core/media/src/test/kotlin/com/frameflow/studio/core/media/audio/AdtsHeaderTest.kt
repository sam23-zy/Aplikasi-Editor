package com.frameflow.studio.core.media.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AdtsHeaderTest {
    @Test
    fun headerMatchesTheStandard() {
        // MPEG-4, no CRC; AAC-LC, 16 kHz (index 8), one channel; a frame of 200 + 7 = 207 bytes.
        assertArrayEquals(bytes(0xFF, 0xF1, 0x60, 0x40, 0x19, 0xFF, 0xFC), AdtsHeader.header(200, 16_000, 1))
    }

    @Test
    fun stereoFortyEightKilohertz() {
        // Sampling index 3, two channels, a frame of 371 + 7 = 378 bytes.
        assertArrayEquals(bytes(0xFF, 0xF1, 0x4C, 0x80, 0x2F, 0x5F, 0xFC), AdtsHeader.header(371, 48_000, 2))
    }

    @Test
    fun unsupportedRateIsRefused() {
        assertThrows(IllegalArgumentException::class.java) { AdtsHeader.header(10, 12_345, 1) }
    }

    @Test
    fun theFrameLengthAndChannelsMustFitTheHeader() {
        // Thirteen bits of frame length, header included: 8,191 bytes at most.
        assertEquals(7, AdtsHeader.header(8_184, 16_000, 1).size)
        assertThrows(IllegalArgumentException::class.java) { AdtsHeader.header(8_185, 16_000, 1) }
        assertThrows(IllegalArgumentException::class.java) { AdtsHeader.header(-1, 16_000, 1) }
        assertThrows(IllegalArgumentException::class.java) { AdtsHeader.header(10, 16_000, 0) }
        assertThrows(IllegalArgumentException::class.java) { AdtsHeader.header(10, 16_000, 8) }
    }

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }
}
