package com.frameflow.studio.core.autoedit.beat

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

class BeatTrackerTest {

    @Test
    fun fftMatchesAPlainDft() {
        val random = Random(5)
        val input = FloatArray(64) { random.nextFloat() * 2f - 1f }
        val re = input.copyOf()
        val im = FloatArray(64)

        Fft.forward(re, im)

        for (k in 0 until 64) {
            var expectedRe = 0.0
            var expectedIm = 0.0
            for (n in 0 until 64) {
                expectedRe += input[n] * cos(2 * PI * k * n / 64)
                expectedIm -= input[n] * sin(2 * PI * k * n / 64)
            }
            assertEquals(expectedRe, re[k].toDouble(), 1e-3, "re[$k]")
            assertEquals(expectedIm, im[k].toDouble(), 1e-3, "im[$k]")
        }
    }

    @Test
    fun clickTrainsGiveTheirTempoAndBeats() {
        for (bpm in listOf(90.0, 120.0, 150.0)) {
            val grid = BeatTracker.analyze(Signals.clicks(bpm, SECONDS), Signals.RATE)
            val clicks = Signals.beatTimesUs(bpm, SECONDS)

            assertTrue(abs(grid.bpm - bpm) <= 1.0, "$bpm BPM clicks gave ${grid.bpm}")
            val late = grid.beatsUs.filter { it > 2_000_000 }
            assertTrue(late.size > 10, "$bpm BPM: ${late.size} beats after 2 s")
            for (beat in late) {
                val nearest = clicks.minOf { abs(it - beat) }
                assertTrue(nearest <= 20_000, "$bpm BPM: beat at $beat is $nearest µs from a click")
            }
            assertTrue(grid.confidence >= 0.6f, "$bpm BPM confidence ${grid.confidence}")
        }
    }

    @Test
    fun drumPatternWithOffbeatHatsIsNotDoubled() {
        val grid = BeatTracker.analyze(Signals.drums(120.0, SECONDS), Signals.RATE)

        assertTrue(grid.bpm in 119.0..121.0, "drums gave ${grid.bpm}")
        assertTrue(!grid.isWeak, "drums confidence ${grid.confidence}")
    }

    @Test
    fun silenceHasNoConfidence() {
        val grid = BeatTracker.analyze(FloatArray(10 * Signals.RATE), Signals.RATE)

        assertEquals(0f, grid.confidence)
        assertTrue(grid.isWeak)
    }

    @Test
    fun noiseIsWeak() {
        val grid = BeatTracker.analyze(Signals.whiteNoise(10.0, seed = 7), Signals.RATE)

        assertTrue(grid.isWeak, "noise confidence ${grid.confidence}")
    }

    @Test
    fun accentedBeatsAreTheDownbeats() {
        val grid = BeatTracker.analyze(Signals.accented(120.0, SECONDS), Signals.RATE)
        val kicks = Signals.beatTimesUs(120.0, SECONDS).filterIndexed { index, _ -> index % 4 == 0 }

        assertTrue(grid.downbeatsUs.size >= 5, "downbeats ${grid.downbeatsUs}")
        for (downbeat in grid.downbeatsUs) {
            val nearest = kicks.minOf { abs(it - downbeat) }
            assertTrue(nearest <= 20_000, "downbeat at $downbeat is $nearest µs from a kick")
        }
        grid.downbeatsUs.zipWithNext { a, b -> assertEquals(2_000_000.0, (b - a).toDouble(), 30_000.0) }
    }

    @Test
    fun exactGridHasItsBeatsAndBars() {
        val grid = BeatGrid.exact(120.0, 16)

        assertEquals(List(16) { it * 500_000L }, grid.beatsUs)
        assertEquals(listOf(0L, 2_000_000L, 4_000_000L, 6_000_000L), grid.downbeatsUs)
        assertEquals(1f, grid.confidence)
        assertEquals(500_000L, grid.beatUs)
    }

    private companion object {
        const val SECONDS = 20.0
    }
}
