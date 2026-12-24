package com.frameflow.studio.core.autoedit.music

import com.frameflow.studio.core.autoedit.music.synth.Limiter
import com.frameflow.studio.core.autoedit.music.synth.Reverb
import com.frameflow.studio.core.autoedit.music.synth.Rng
import com.frameflow.studio.core.autoedit.music.synth.ScoreRenderer
import com.frameflow.studio.core.autoedit.music.synth.voice
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

class SynthTest {

    @Test
    fun everyInstrumentSoundsAndFallsSilent() {
        for (instrument in Instrument.entries) {
            val lengthFrames = RATE / 2
            val voice = instrument.voice(pitch = 60, velocity = 1f, lengthFrames = lengthFrames, sampleRate = RATE, rng = Rng(1))
            val left = FloatArray(BLOCK)
            val right = FloatArray(BLOCK)
            var rendered = 0
            var loudest = 0f
            var sounding = true
            while (sounding && rendered < lengthFrames + 2 * RATE) {
                left.fill(0f)
                right.fill(0f)
                sounding = voice.render(left, right, 0, BLOCK)
                for (i in 0 until BLOCK) {
                    assertTrue(!left[i].isNaN() && !right[i].isNaN(), "$instrument made NaN")
                    loudest = max(loudest, max(abs(left[i]), abs(right[i])))
                }
                rendered += BLOCK
            }
            assertTrue(loudest > 0.01f, "$instrument is silent")
            assertTrue(loudest <= 4f, "$instrument peaks at $loudest")
            assertTrue(!sounding, "$instrument still sounds after ${rendered.toFloat() / RATE} s")
        }
    }

    @Test
    fun kickPitchDrops() {
        val kick = mono(Instrument.KICK, seconds = 0.2)

        val early = frequency(kick, from = 0.005, to = 0.025)
        val late = frequency(kick, from = 0.06, to = 0.1)

        assertTrue(early > 1.5 * late, "the kick sounds at $early Hz early and $late Hz late")
    }

    @Test
    fun pluckDecays() {
        val pluck = mono(Instrument.PLUCK, seconds = 1.0, lengthSeconds = 1.0)

        val start = rms(pluck, 0.0, 0.1)
        val end = rms(pluck, 0.9, 1.0)

        assertTrue(start > 3 * end, "pluck rms $start then $end")
    }

    @Test
    fun limiterHoldsItsCeiling() {
        val ceiling = 10.0.pow(-1.0 / 20).toFloat()
        val limiter = Limiter(ceiling, RATE)
        var peak = 0f

        for (n in 0 until RATE) {
            val x = (2.0 * sin(2 * PI * 220 * n / RATE)).toFloat()
            limiter.process(x, x)
            peak = max(peak, max(abs(limiter.outLeft), abs(limiter.outRight)))
        }

        assertTrue(peak <= ceiling + 1e-4f, "limited peak $peak")
        assertTrue(peak > ceiling * 0.9f, "limited peak $peak is far under the ceiling")
    }

    @Test
    fun reverbTailRingsAndDies() {
        val reverb = Reverb(RATE)
        val out = FloatArray(5 * RATE)
        for (n in out.indices) {
            reverb.process(if (n == 0) 1f else 0f)
            out[n] = abs(reverb.outLeft) + abs(reverb.outRight)
        }

        val early = (0 until RATE / 5).maxOf { out[it] }
        val after = rms(out, 0.2, 0.3)
        val late = rms(out, 4.0, 4.1)

        assertTrue(after > 0f, "no tail after 200 ms")
        assertTrue(late < early * 1e-3f, "tail at 4 s is $late against $early")
    }

    @Test
    fun rendererIsDeterministicStreamsAndHasItsLength() {
        val score = sampleScore()

        val small = render(score, block = 512)
        val large = render(score, block = 4_096)
        val again = render(score, block = 4_096)

        assertEquals(192_000L, score.frames(RATE))
        assertEquals(score.frames(RATE), ScoreRenderer(score, RATE).totalFrames)
        assertContentEquals(small, large)
        assertContentEquals(large, again)
        assertTrue(small.any { it != 0.toShort() })
    }

    @Test
    fun renderEndsWithoutAClick() {
        val pcm = render(sampleScore(), block = 4_096)

        val tail = pcm.copyOfRange(pcm.size - 2 * (RATE / 500), pcm.size)

        assertTrue(tail.all { abs(it.toInt()) < 328 }, "the last 2 ms reach ${tail.maxOf { abs(it.toInt()) }}")
    }

    private fun sampleScore(): Score {
        val events = buildList {
            for (beat in 0 until 8) {
                add(NoteEvent(beat.toDouble(), 0.5, if (beat % 2 == 0) Instrument.KICK else Instrument.SNARE, 36, 1f))
                add(NoteEvent(beat + 0.5, 0.25, Instrument.HAT, 42, 0.7f))
            }
            add(NoteEvent(0.0, 4.0, Instrument.PAD, 57, 0.8f))
            add(NoteEvent(4.0, 4.0, Instrument.PAD, 60, 0.8f))
            add(NoteEvent(0.0, 1.0, Instrument.SAW_BASS, 45, 0.9f))
            add(NoteEvent(2.0, 1.0, Instrument.SUB_BASS, 45, 0.9f))
            add(NoteEvent(1.0, 0.5, Instrument.PLUCK, 69, 0.8f))
            add(NoteEvent(3.0, 1.0, Instrument.EPIANO, 64, 0.8f))
            add(NoteEvent(5.0, 1.0, Instrument.BELL, 76, 0.6f))
            add(NoteEvent(6.0, 1.5, Instrument.LEAD, 72, 0.7f))
            add(NoteEvent(7.0, 0.25, Instrument.ARP, 79, 0.7f))
            add(NoteEvent(7.5, 0.25, Instrument.CLAP, 39, 0.9f))
            add(NoteEvent(7.75, 0.25, Instrument.SHAKER, 70, 0.6f))
        }
        val mix = MixSettings(
            reverbSend = mapOf(Bus.PAD to 0.3f, Bus.KEYS to 0.25f),
            delaySend = mapOf(Bus.LEAD to 0.3f),
            masterGainDb = 0f,
        )
        return Score(bpm = 120.0, bars = 2, events = events, mix = mix, seed = 42)
    }

    /** Every frame the renderer hands over, which must be exactly the score's length. */
    private fun render(score: Score, block: Int): ShortArray {
        val out = ShortArray((score.frames(RATE) * 2).toInt())
        var at = 0
        ScoreRenderer(score, RATE).render(block) { pcm, frames ->
            assertTrue(frames in 1..block, "a block of $frames frames")
            assertTrue(at + frames * 2 <= out.size, "more frames than the score's length")
            pcm.copyInto(out, at, 0, frames * 2)
            at += frames * 2
        }
        assertEquals(out.size, at, "fewer frames than the score's length")
        return out
    }

    private fun mono(instrument: Instrument, seconds: Double, lengthSeconds: Double = 0.5): FloatArray {
        val voice = instrument.voice(pitch = 57, velocity = 1f, lengthFrames = (lengthSeconds * RATE).toInt(), sampleRate = RATE, rng = Rng(3))
        val frames = (seconds * RATE).toInt()
        val left = FloatArray(frames)
        val right = FloatArray(frames)
        voice.render(left, right, 0, frames)
        return FloatArray(frames) { left[it] + right[it] }
    }

    /** The pitch between [from] and [to] seconds, from the spacing of its zero crossings. */
    private fun frequency(signal: FloatArray, from: Double, to: Double): Double {
        val start = (from * RATE).toInt()
        val end = (to * RATE).toInt()
        val crossings = (start + 1 until end).filter { (signal[it - 1] < 0f) != (signal[it] < 0f) }
        assertTrue(crossings.size >= 2, "only ${crossings.size} zero crossings")
        val halfPeriods = crossings.size - 1
        return halfPeriods / 2.0 / ((crossings.last() - crossings.first()).toDouble() / RATE)
    }

    private fun rms(signal: FloatArray, from: Double, to: Double): Float {
        val start = (from * RATE).toInt()
        val end = (to * RATE).toInt()
        var sum = 0.0
        for (i in start until end) sum += signal[i].toDouble() * signal[i]
        return sqrt(sum / (end - start)).toFloat()
    }

    private companion object {
        const val RATE = 48_000
        const val BLOCK = 1_024
    }
}
