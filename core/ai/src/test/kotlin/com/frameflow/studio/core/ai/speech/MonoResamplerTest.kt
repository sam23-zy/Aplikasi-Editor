package com.frameflow.studio.core.ai.speech

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

class MonoResamplerTest {
    /** [seconds] of a [hertz] tone at [rate], [amplitude] of full scale, in every one of [channels]. */
    private fun tone(hertz: Double, rate: Int, seconds: Double, channels: Int, amplitude: Double = 0.5): ShortArray {
        val frames = (rate * seconds).toInt()
        return ShortArray(frames * channels) { i -> (amplitude * 32767 * sin(2 * PI * hertz * (i / channels) / rate)).roundToInt().toShort() }
    }

    private fun ShortArray.middle(): ShortArray = copyOfRange(size / 4, size * 3 / 4)

    private fun ShortArray.rms(): Double = sqrt(sumOf { it.toDouble() * it } / size)

    private fun MonoResampler.all(input: ShortArray, piece: Int = input.size): ShortArray {
        val out = mutableListOf<Short>()
        var at = 0
        while (at < input.size) {
            val count = minOf(piece, input.size - at)
            out += push(input.copyOfRange(at, at + count), count).toList()
            at += count
        }
        out += finish().toList()
        return out.toShortArray()
    }

    @Test
    fun aOneKilohertzToneKeepsItsFrequencyAndLevel() {
        val input = tone(1_000.0, 44_100, 2.0, channels = 2)

        val output = MonoResampler(44_100, 2).all(input)

        assertTrue(abs(output.size - 32_000) <= 2, "2 s at 16 kHz, got ${output.size}")
        val middle = output.middle()
        val crossings = (1 until middle.size).count { (middle[it - 1] < 0) != (middle[it] < 0) }
        val hertz = crossings / 2.0 / (middle.size / 16_000.0)
        assertTrue(abs(hertz - 1_000) <= 5, "frequency $hertz")
        val levelDb = 20 * log10(middle.rms() / (0.5 * 32767 / sqrt(2.0)))
        assertTrue(abs(levelDb) <= 0.5, "level $levelDb dB")
    }

    @Test
    fun contentAboveEightKilohertzIsRemoved() {
        val input = tone(10_000.0, 44_100, 1.0, channels = 1)

        val output = MonoResampler(44_100, 1).all(input)

        val dropDb = 20 * log10(input.middle().rms() / output.middle().rms().coerceAtLeast(1e-9))
        assertTrue(dropDb >= 40, "only $dropDb dB lower")
    }

    @Test
    fun chunkedInputMatchesWholeInput() {
        val input = tone(440.0, 48_000, 1.0, channels = 2)

        val whole = MonoResampler(48_000, 2).all(input)
        val chunked = MonoResampler(48_000, 2).all(input, piece = 1_000)
        val oddPieces = MonoResampler(48_000, 2).all(input, piece = 777)

        assertEquals(whole.size, chunked.size)
        assertEquals(whole.size, oddPieces.size)
        assertTrue(whole.indices.all { abs(whole[it] - chunked[it]) <= 1 && abs(whole[it] - oddPieces[it]) <= 1 })
    }

    @Test
    fun sixteenKilohertzPassesThrough() {
        val input = tone(300.0, 16_000, 0.5, channels = 1)

        val output = MonoResampler(16_000, 1).all(input, piece = 999)

        assertTrue(input.contentEquals(output))
        assertEquals(16_000, MonoResampler.OUTPUT_RATE)
    }

    @Test
    fun lowerRatesAreRaised() {
        val input = tone(1_000.0, 8_000, 1.0, channels = 1)

        val output = MonoResampler(8_000, 1).all(input)

        assertTrue(abs(output.size - 16_000) <= 2, "1 s at 16 kHz, got ${output.size}")
        val levelDb = 20 * log10(output.middle().rms() / (0.5 * 32767 / sqrt(2.0)))
        assertTrue(abs(levelDb) <= 0.5, "level $levelDb dB")
    }
}
