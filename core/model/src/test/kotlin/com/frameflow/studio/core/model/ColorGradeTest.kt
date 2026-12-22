package com.frameflow.studio.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ColorGradeTest {

    @Test
    fun defaultsAreIdentity() {
        val grade = ColorGrade()

        assertTrue(grade.isIdentity)
        assertTrue(grade.isValid)
        Adjustment.entries.forEach { assertEquals(0f, grade.adjustments[it], it.name) }
    }

    @Test
    fun with_clampsToTheAdjustmentsRange() {
        val adjustments = Adjustments()

        assertEquals(1f, adjustments.with(Adjustment.EXPOSURE, 3f).exposure)
        assertEquals(-1f, adjustments.with(Adjustment.VIGNETTE, -7f).vignette)
        assertEquals(0f, adjustments.with(Adjustment.SHARPNESS, -1f).sharpness)
        assertEquals(0.4f, adjustments.with(Adjustment.SHARPNESS, 0.4f)[Adjustment.SHARPNESS])
        assertSame(adjustments, adjustments.with(Adjustment.CONTRAST, Float.NaN))
        assertSame(adjustments, adjustments.with(Adjustment.CONTRAST, Float.POSITIVE_INFINITY))
        assertEquals(Adjustments(), adjustments.with(Adjustment.TINT, -0f), "minus zero is stored as zero")
        assertFalse(adjustments.with(Adjustment.TEMPERATURE, 0.3f).isIdentity)
    }

    @Test
    fun everyAdjustmentHasItsOwnField() {
        val all = Adjustment.entries.fold(Adjustments()) { acc, a -> acc.with(a, 0.5f) }

        Adjustment.entries.forEach { assertEquals(0.5f, all[it], it.name) }
        assertTrue(all.isValid)
        assertFalse(Adjustments(exposure = 1.5f).isValid)
        assertFalse(Adjustments(sharpness = -0.1f).isValid)
        assertFalse(Adjustments(blacks = Float.NaN).isValid)
    }

    @Test
    fun filterAtZeroIntensityIsIdentity() {
        assertTrue(ColorGrade(filter = FilterChoice.builtin("mono", intensity = 0f)).isIdentity)
        assertFalse(ColorGrade(filter = FilterChoice.builtin("mono")).isIdentity)
        assertEquals("builtin:mono", FilterChoice.builtin("mono").id)
        assertEquals("lut:abc", FilterChoice.lut("abc").id)
    }

    @Test
    fun curvesOnTheDiagonalAreIdentity() {
        val diagonal = listOf(CurvePoint(0f, 0f), CurvePoint(0.5f, 0.5f), CurvePoint(1f, 1f))

        assertTrue(ToneCurves(master = diagonal).isIdentity)
        assertTrue(ToneCurves().isIdentity)
        val lifted = ToneCurves().with(CurveChannel.RED, listOf(CurvePoint(0f, 0f), CurvePoint(0.5f, 0.7f), CurvePoint(1f, 1f)))
        assertFalse(lifted.isIdentity)
        assertEquals(0.7f, lifted.points(CurveChannel.RED)[1].y)
        assertEquals(ToneCurves.Straight, lifted.points(CurveChannel.MASTER))
    }

    @Test
    fun invalidCurves() {
        fun valid(points: List<CurvePoint>) = ToneCurves(green = points).isValid

        assertTrue(valid(listOf(CurvePoint(0f, 0.1f), CurvePoint(0.3f, 0.6f), CurvePoint(1f, 0.9f))))
        assertFalse(valid(listOf(CurvePoint(0f, 0f), CurvePoint(0.6f, 0.5f), CurvePoint(0.4f, 0.5f), CurvePoint(1f, 1f))), "unsorted")
        assertFalse(valid(listOf(CurvePoint(0f, 0f), CurvePoint(0.5f, 0.5f), CurvePoint(0.5f, 0.6f), CurvePoint(1f, 1f))), "repeated x")
        assertFalse(valid(listOf(CurvePoint(0.1f, 0f), CurvePoint(1f, 1f))), "does not start at 0")
        assertFalse(valid(listOf(CurvePoint(0f, 0f), CurvePoint(0.9f, 1f))), "does not end at 1")
        assertFalse(valid(listOf(CurvePoint(0f, 0f), CurvePoint(0.5f, 1.2f), CurvePoint(1f, 1f))), "y above 1")
        assertFalse(valid(listOf(CurvePoint(0f, 0f))), "one point")
        assertFalse(valid((0..16).map { CurvePoint(it / 16f, it / 16f) }), "17 points")
        assertFalse(valid(listOf(CurvePoint(0f, Float.NaN), CurvePoint(1f, 1f))), "not a number")
    }

    @Test
    fun invalidFilterIds() {
        assertTrue(FilterChoice("builtin:teal_orange").isValid)
        assertTrue(FilterChoice("lut:Ab-9_x", intensity = 0.5f).isValid)
        listOf("x:y", "lut:", "lut:a/b", "lut:" + "a".repeat(65), "builtin:mono ", "mono").forEach {
            assertFalse(FilterChoice(it).isValid, it)
        }
        assertFalse(FilterChoice("lut:a", intensity = 1.5f).isValid)
        assertFalse(FilterChoice("lut:a", intensity = Float.NaN).isValid)
        assertFalse(ColorGrade(filter = FilterChoice("evil:x")).isValid)
    }

    @Test
    fun withHsl_identityRemovesTheBand() {
        val shifted = ColorGrade().withHsl(HslBand.BLUE, HslShift(saturation = -1f))

        assertEquals(mapOf(HslBand.BLUE to HslShift(saturation = -1f)), shifted.hsl)
        assertFalse(shifted.isIdentity)
        assertEquals(ColorGrade(), shifted.withHsl(HslBand.BLUE, HslShift()))
        assertFalse(ColorGrade(hsl = mapOf(HslBand.RED to HslShift(hue = 2f))).isValid)
    }

    @Test
    fun hslBandsRunRoundTheColourWheel() {
        assertEquals(
            listOf(0f, 30f, 60f, 120f, 180f, 240f, 270f, 300f),
            HslBand.entries.map { it.centerDegrees },
        )
    }
}
