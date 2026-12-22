package com.frameflow.studio.core.media.audio

import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Test

class LevelMeterTest {
    @Test
    fun silenceIsZero() {
        assertEquals(0f, LevelMeter.levelOf(ShortArray(4_800), 4_800), 0f)
        assertEquals(0f, LevelMeter.levelOf(ShortArray(0), 0), 0f)
    }

    @Test
    fun fullScaleSineIsNearOne() {
        // A full-scale sine is 3 dB under full scale.
        assertEquals(0.95f, LevelMeter.levelOf(sine(32_767.0), 4_800), 0.005f)
    }

    @Test
    fun minusThirtyDbIsHalf() {
        val amplitude = 32_767 * sqrt(2.0) * 10.0.pow(-30.0 / 20)

        assertEquals(0.5f, LevelMeter.levelOf(sine(amplitude), 4_800), 0.005f)
    }

    @Test
    fun onlyTheCountedSamplesAreMeasured() {
        val pcm = sine(32_767.0).copyOf(9_600)

        assertEquals(LevelMeter.levelOf(sine(32_767.0), 4_800), LevelMeter.levelOf(pcm, 4_800), 0f)
        assertEquals(0f, LevelMeter.levelOf(ShortArray(4_800) + sine(32_767.0), 4_800), 0f)
    }

    private fun sine(amplitude: Double) = ShortArray(4_800) { (amplitude * sin(2 * PI * 1_000 * it / 48_000)).roundToInt().toShort() }
}
