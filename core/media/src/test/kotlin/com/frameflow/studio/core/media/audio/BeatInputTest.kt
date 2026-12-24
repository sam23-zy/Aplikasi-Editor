package com.frameflow.studio.core.media.audio

import com.frameflow.studio.core.autoedit.beat.BeatTracker
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

/** Decoded sound as the beat tracker hears it: mono, near 22 050 Hz, fed in as it comes. */
class BeatInputTest {
    @Test
    fun theRateIsTheNearestAbove22050ByAWholeFactor() {
        assertEquals(2, BeatInput.factorFor(44_100))
        assertEquals(2, BeatInput.factorFor(48_000))
        assertEquals(4, BeatInput.factorFor(96_000))
        assertEquals(1, BeatInput.factorFor(22_050))
        assertEquals(1, BeatInput.factorFor(32_000))
        assertEquals(1, BeatInput.factorFor(8_000))
    }

    @Test
    fun stereoClicksAt48kHzGiveTheirTempo() {
        val rate = 48_000
        val seconds = 20.0
        val bpm = 120.0
        val beatsUs = generateSequence(0.25) { it + 60 / bpm }.takeWhile { it < seconds - 0.05 }.map { (it * 1e6).toLong() }.toList()
        val mono = FloatArray((seconds * rate).toInt())
        for (atUs in beatsUs) {
            val start = (atUs * rate / 1_000_000).toInt()
            for (i in 0 until rate / 500) {
                val t = i.toDouble() / rate
                mono[start + i] += (0.8 * exp(-t) * sin(2 * PI * 1_000 * t)).toFloat()
            }
        }
        // Clicks on the left only: the mix still hears them.
        val stereo = ShortArray(mono.size * 2) { if (it % 2 == 0) (mono[it / 2] * 32_767).roundToInt().toShort() else 0 }
        val input = BeatInput()

        for (from in stereo.indices step BLOCK) {
            val count = minOf(BLOCK, stereo.size - from)
            input.accept(stereo.copyOfRange(from, from + count), count, rate, channels = 2)
        }
        val grid = BeatTracker.track(checkNotNull(input.finish()))

        assertTrue(abs(grid.bpm - bpm) <= 1.0, "gave ${grid.bpm}")
        val late = grid.beatsUs.filter { it > 2_000_000 }
        assertTrue(late.size > 10, "${late.size} beats after 2 s")
        assertTrue(late.all { beat -> beatsUs.minOf { abs(it - beat) } <= 20_000 }, "beats away from the clicks: $late")
    }

    @Test
    fun noSoundIsNoEnvelope() {
        assertNull(BeatInput().finish())
        assertNull(BeatInput().apply { accept(ShortArray(4), 4, sampleRate = 0, channels = 2) }.finish())
    }

    private companion object {
        /** 2 049 stereo frames: an odd number, so a pair of frames to average is now and then split between blocks. */
        const val BLOCK = 4_098
    }
}
