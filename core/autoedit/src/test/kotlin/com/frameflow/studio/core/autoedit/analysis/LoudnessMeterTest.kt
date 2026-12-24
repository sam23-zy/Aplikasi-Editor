package com.frameflow.studio.core.autoedit.analysis

import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

class LoudnessMeterTest {
    private val rate = 48_000

    /** [seconds] of mono sound from [value] at each sample, fed in blocks of 1000 values. */
    private fun LoudnessMeter.feed(seconds: Double, channels: Int = 1, value: (frame: Int, channel: Int) -> Double) {
        val frames = (seconds * rate).roundToInt()
        val block = ShortArray(1000 * channels)
        var frame = 0
        while (frame < frames) {
            val count = minOf(1000, frames - frame)
            for (i in 0 until count) for (c in 0 until channels) block[i * channels + c] = (value(frame + i, c) * 32767).roundToInt().toShort()
            add(block, count * channels, rate, channels)
            frame += count
        }
    }

    @Test
    fun windowsAreQuarterSeconds() {
        val meter = LoudnessMeter()
        meter.feed(1.0) { frame, _ -> if (frame % 2 == 0) 1.0 else -1.0 }

        val windows = meter.finish()

        assertEquals(4, windows.size)
        assertTrue(windows.all { it in -0.01f..0f }, windows.toString())
    }

    @Test
    fun halfScaleSineIsAboutMinusNine() {
        val meter = LoudnessMeter()
        meter.feed(0.5) { frame, _ -> 0.5 * sin(2 * PI * 440 * frame / rate) }

        val windows = meter.finish()

        assertEquals(2, windows.size)
        assertTrue(windows.all { it in -9.2f..-8.85f }, windows.toString())
    }

    @Test
    fun silenceSitsAtTheFloor() {
        val meter = LoudnessMeter()
        meter.feed(0.5) { _, _ -> 0.0 }

        assertEquals(listOf(LoudnessMeter.FLOOR_DB, LoudnessMeter.FLOOR_DB), meter.finish())
    }

    @Test
    fun stereoCountsBothChannels() {
        val meter = LoudnessMeter()
        meter.feed(0.25, channels = 2) { frame, channel -> if (channel == 0) (if (frame % 2 == 0) 1.0 else -1.0) else 0.0 }

        val window = meter.finish().single()

        assertEquals(-3.01f, window, 0.02f)
    }

    @Test
    fun aShortLastWindowStillCounts() {
        val meter = LoudnessMeter()
        meter.feed(0.3) { frame, _ -> if (frame % 2 == 0) 0.5 else -0.5 }

        val windows = meter.finish()

        assertEquals(2, windows.size)
        assertEquals(-6.02f, windows.last(), 0.02f)
    }

    @Test
    fun stopsAtTheLimit() {
        val meter = LoudnessMeter(limitUs = 1_000_000L)
        meter.feed(3.0) { frame, _ -> if (frame % 2 == 0) 1.0 else -1.0 }

        assertEquals(4, meter.finish().size)
        assertEquals(600_000_000L, LoudnessMeter.LIMIT_US)
    }
}
