package com.frameflow.studio.core.media.render

import com.frameflow.studio.core.model.TransitionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the transition effects draw at a given time, worked out before the GPU sees it. */
class TransitionEffectsTest {
    private val blurIn = TransitionWindow(TransitionKind.BLUR, startUs = 2_000_000, durationUs = 1_000_000, incoming = true)

    @Test
    fun blurIsWidestAtTheMiddleOfTheTransition() {
        val blur = TransitionBlurEffect(blurIn, shortSidePx = 720)

        // 2.5 % of the shorter side.
        assertEquals(18f, blur.sigmaAt(2_500_000), 1e-4f)
        assertEquals(18f, blur.sigmaAt(2_200_000), 1e-4f)
    }

    @Test
    fun blurEndsSharp() {
        val blur = TransitionBlurEffect(blurIn, shortSidePx = 720)

        assertEquals(TransitionBlurEffect.SHARP_SIGMA, blur.sigmaAt(3_000_000), 0f)
        assertTrue(blur.sigmaAt(2_900_000) < 18f)
    }

    @Test
    fun noGlitchMovesNothing() {
        assertTrue(GlitchPattern.shifts(step = 7, amount = 0f).all { it == 0f })
        assertEquals(0f, GlitchPattern.split(0f), 0f)
    }

    @Test
    fun theBandsHoldForFiftyMilliseconds() {
        val step = GlitchPattern.stepOf(2_000_000)

        assertEquals(step, GlitchPattern.stepOf(2_049_999))
        assertEquals(step + 1, GlitchPattern.stepOf(2_050_000))
        assertTrue(GlitchPattern.shifts(step, 1f).contentEquals(GlitchPattern.shifts(step, 1f)))
    }

    @Test
    fun bandsMoveWithinEightPercentOfTheWidthAndChangeEachStep() {
        val patterns = (0L until 200L).map { GlitchPattern.shifts(it, 1f) }

        assertEquals(GlitchPattern.BANDS, patterns.first().size)
        assertTrue(patterns.all { pattern -> pattern.all { it in -0.08f..0.08f } })
        assertTrue(patterns.all { pattern -> pattern.any { it != 0f } })
        assertFalse(patterns.all { it.contentEquals(patterns.first()) })
        assertNotEquals(patterns[0].toList(), patterns[1].toList())
        // Half strength halves every shift.
        val half = GlitchPattern.shifts(5, 0.5f)
        patterns[5].forEachIndexed { band, shift -> assertEquals(shift / 2, half[band], 1e-6f) }
    }

    @Test
    fun theColourSplitIsTwoPercentAtMost() {
        assertEquals(0.02f, GlitchPattern.split(1f), 1e-6f)
        assertEquals(0.01f, GlitchPattern.split(0.5f), 1e-6f)
    }
}
