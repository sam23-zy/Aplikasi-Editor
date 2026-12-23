package com.frameflow.studio.core.media.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PcmRangeTest {
    // At 1 kHz a sample frame lasts exactly 1 ms.
    private val rate = 1_000

    @Test
    fun aBlockInsideTheRangeIsKeptWhole() {
        assertEquals(0 until 1024, PcmRange.kept(startUs = 0, frames = 1024, sampleRate = 44_100, fromUs = 0, toUs = Long.MAX_VALUE))
    }

    @Test
    fun theStartIsTrimmedToTheFirstFrameAtOrAfterIt() {
        assertEquals(250 until 1000, PcmRange.kept(startUs = 0, frames = 1000, sampleRate = rate, fromUs = 250_000, toUs = Long.MAX_VALUE))
        assertEquals(251 until 1000, PcmRange.kept(startUs = 0, frames = 1000, sampleRate = rate, fromUs = 250_001, toUs = Long.MAX_VALUE))
    }

    @Test
    fun theEndIsTrimmedBeforeTheFrameAtIt() {
        assertEquals(0 until 500, PcmRange.kept(startUs = 0, frames = 1000, sampleRate = rate, fromUs = 0, toUs = 500_000))
        assertEquals(0 until 501, PcmRange.kept(startUs = 0, frames = 1000, sampleRate = rate, fromUs = 0, toUs = 500_001))
    }

    @Test
    fun aBlockOffsetInTimeIsTrimmedFromItsOwnStart() {
        assertEquals(100 until 300, PcmRange.kept(startUs = 2_000_000, frames = 1000, sampleRate = rate, fromUs = 2_100_000, toUs = 2_300_000))
    }

    @Test
    fun blocksOutsideTheRangeKeepNothing() {
        assertTrue(PcmRange.kept(startUs = 0, frames = 1000, sampleRate = rate, fromUs = 1_000_000, toUs = 2_000_000).isEmpty())
        assertTrue(PcmRange.kept(startUs = 3_000_000, frames = 1000, sampleRate = rate, fromUs = 1_000_000, toUs = 2_000_000).isEmpty())
    }

    @Test
    fun aRangeOfTheWholeFileNeverOverflows() {
        assertEquals(0 until 4096, PcmRange.kept(startUs = 9_000_000_000L, frames = 4096, sampleRate = 192_000, fromUs = 0, toUs = Long.MAX_VALUE))
    }
}
