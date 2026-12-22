package com.frameflow.studio.core.media.audio

import com.frameflow.studio.core.media.render.GainRamp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GainCurveTest {

    @Test
    fun equalPowerCrossfadeKeepsPower() {
        val rising = GainCurve(1f, listOf(GainRamp(startUs = 0, durationUs = 1_000_000, rising = true)))
        val falling = GainCurve(1f, listOf(GainRamp(startUs = 0, durationUs = 1_000_000, rising = false)))

        for (step in 0 until 10) {
            val timeUs = step * 100_000L + 50_000
            val power = rising.gainAt(timeUs).squared() + falling.gainAt(timeUs).squared()
            assertEquals("at $timeUs", 1f, power, 1e-5f)
        }
    }

    @Test
    fun volumeMultipliesTheRamps() {
        val curve = GainCurve(
            volume = 0.5f,
            ramps = listOf(GainRamp(0, 1_000_000, rising = true), GainRamp(2_000_000, 1_000_000, rising = false)),
        )

        assertEquals(0f, curve.gainAt(-1), 0f)
        assertEquals(0.5f * sin(PI / 4).toFloat(), curve.gainAt(500_000), 1e-5f)
        assertEquals(0.5f, curve.gainAt(1_500_000), 0f)
        assertEquals(0.5f * cos(PI / 4).toFloat(), curve.gainAt(2_500_000), 1e-5f)
        assertEquals(0f, curve.gainAt(3_000_000), 0f)
    }

    @Test
    fun unityRegionEndsAtTheNextRamp() {
        val curve = GainCurve(1f, listOf(GainRamp(0, 1_000_000, rising = true), GainRamp(3_000_000, 500_000, rising = false)))

        assertNull("rising", curve.isUnity(500_000))
        assertEquals(3_000_000L, curve.isUnity(1_000_000))
        assertEquals(3_000_000L, curve.isUnity(2_999_999))
        assertNull("the fade-out starts here", curve.isUnity(3_000_000))
        assertNull("faded out", curve.isUnity(4_000_000))
        assertEquals(Long.MAX_VALUE, GainCurve(1f, emptyList()).isUnity(0))
        assertNull("louder", GainCurve(2f, emptyList()).isUnity(0))
    }

    private fun Float.squared() = this * this
}
