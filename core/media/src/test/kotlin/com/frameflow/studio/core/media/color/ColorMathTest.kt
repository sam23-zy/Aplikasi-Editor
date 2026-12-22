package com.frameflow.studio.core.media.color

import com.frameflow.studio.core.model.Adjustment
import com.frameflow.studio.core.model.Adjustments
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.CurvePoint
import com.frameflow.studio.core.model.FilterChoice
import com.frameflow.studio.core.model.HslBand
import com.frameflow.studio.core.model.HslShift
import com.frameflow.studio.core.model.ToneCurves
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

class ColorMathTest {

    private fun grade(vararg values: Pair<Adjustment, Float>) =
        ColorGrade(adjustments = values.fold(Adjustments()) { acc, (adjustment, value) -> acc.with(adjustment, value) })

    private fun graded(grade: ColorGrade, r: Float, g: Float, b: Float, x: Float = 0.5f, y: Float = 0.5f, lut: Lut3d? = null): FloatArray {
        val pixel = floatArrayOf(r, g, b)
        ColorMath.apply(pixel, x, y, PreparedGrade.of(grade, lut))
        return pixel
    }

    private fun graded(grade: ColorGrade, v: Float): Float = graded(grade, v, v, v)[0]

    private fun assertColour(expected: FloatArray, actual: FloatArray, tolerance: Float, message: String = "") {
        for (i in 0..2) assertEquals(expected[i], actual[i], tolerance, "$message channel $i of ${actual.toList()}")
    }

    @Test
    fun identityChangesNothing() {
        val random = Random(7)
        repeat(64) {
            val colour = floatArrayOf(random.nextFloat(), random.nextFloat(), random.nextFloat())
            for ((x, y) in listOf(0f to 0f, 0.5f to 0.5f, 1f to 0.3f)) {
                val pixel = colour.copyOf()
                ColorMath.apply(pixel, x, y, PreparedGrade.Identity)
                assertColour(colour, pixel, 1e-6f)
            }
        }
        assertTrue(PreparedGrade.Identity.isIdentity)
    }

    @Test
    fun exposureHalfDoubles() {
        assertEquals(0.5f, graded(grade(Adjustment.EXPOSURE to 0.5f), 0.25f), 1e-6f)
        assertEquals(0.25f, graded(grade(Adjustment.EXPOSURE to -0.5f), 0.5f), 1e-6f)
    }

    @Test
    fun temperatureWarmsAndKeepsGreyLuma() {
        val warm = graded(grade(Adjustment.TEMPERATURE to 1f), 0.5f, 0.5f, 0.5f)
        assertTrue(warm[0] > warm[2], warm.toList().toString())
        assertEquals(0.5f, ColorMath.luma(warm[0], warm[1], warm[2]), 1e-6f)

        val magenta = graded(grade(Adjustment.TINT to 1f), 0.5f, 0.5f, 0.5f)
        assertTrue(magenta[1] < magenta[0] && magenta[1] < magenta[2], magenta.toList().toString())
        assertEquals(0.5f, ColorMath.luma(magenta[0], magenta[1], magenta[2]), 1e-6f)

        val neutral = ColorMath.whiteBalanceGains(0f, 0f)
        assertColour(floatArrayOf(1f, 1f, 1f), neutral, 1e-6f)
    }

    @Test
    fun contrastSpreadsAroundMidGrey() {
        val more = grade(Adjustment.CONTRAST to 0.5f)
        assertTrue(graded(more, 0.25f) < 0.25f)
        assertTrue(graded(more, 0.75f) > 0.75f)
        for (kept in listOf(0f, 0.5f, 1f)) assertEquals(kept, graded(more, kept), 1e-6f)

        val less = grade(Adjustment.CONTRAST to -1f)
        assertEquals(0.375f, graded(less, 0.25f), 1e-6f)
        assertEquals(0.5f, graded(less, 0.5f), 1e-6f)
    }

    @Test
    fun highlightsAndShadowsActOnTheirTones() {
        val shadows = grade(Adjustment.SHADOWS to 1f)
        val lift = { v: Float -> graded(shadows, v) - v }
        assertTrue(lift(0.1f) > 0.2f)
        assertTrue(lift(0.1f) > lift(0.9f))

        val highlights = grade(Adjustment.HIGHLIGHTS to -1f)
        val drop = { v: Float -> v - graded(highlights, v) }
        assertTrue(drop(0.9f) > 0.2f)
        assertTrue(drop(0.9f) > drop(0.1f))
    }

    @Test
    fun whitesAndBlacksMoveTheEnds() {
        assertEquals(1f, graded(grade(Adjustment.WHITES to 1f), 0.8f), 1e-6f)
        assertEquals(0f, graded(grade(Adjustment.BLACKS to -1f), 0.1f), 1e-6f)
        assertTrue(graded(grade(Adjustment.BLACKS to 1f), 0f) > 0.05f, "blacks +100 lifts black")
        assertTrue(graded(grade(Adjustment.WHITES to -1f), 1f) < 0.9f, "whites −100 dims white")
    }

    @Test
    fun brightnessLiftsMidsKeepsEnds() {
        val brighter = grade(Adjustment.BRIGHTNESS to 1f)
        assertEquals(0.5f, graded(brighter, 0.25f), 1e-6f)
        assertEquals(0f, graded(brighter, 0f), 1e-6f)
        assertEquals(1f, graded(brighter, 1f), 1e-6f)
        assertEquals(0.25f, graded(grade(Adjustment.BRIGHTNESS to -1f), 0.5f), 1e-6f)
    }

    @Test
    fun hsl_redHueShiftsPureRedTowardOrange() {
        val grade = ColorGrade().withHsl(HslBand.RED, HslShift(hue = 1f))

        assertColour(floatArrayOf(1f, 0.5f, 0f), graded(grade, 1f, 0f, 0f), 1e-5f)
    }

    @Test
    fun hsl_blueSaturationMinusOneGreysBlue() {
        val grey = graded(ColorGrade().withHsl(HslBand.BLUE, HslShift(saturation = -1f)), 0f, 0f, 1f)

        assertColour(floatArrayOf(0.5f, 0.5f, 0.5f), grey, 1e-5f)
    }

    @Test
    fun hsl_neverTintsGreys() {
        val everything = HslBand.entries.fold(ColorGrade()) { acc, band -> acc.withHsl(band, HslShift(1f, 1f, 1f)) }

        for (v in listOf(0f, 0.2f, 0.5f, 0.8f, 1f)) {
            assertColour(floatArrayOf(v, v, v), graded(everything, v, v, v), 1e-6f, "grey $v")
        }
    }

    @Test
    fun hsl_bandsBetweenCentresBlend() {
        // 45° lies halfway between orange (30°) and yellow (60°): half of orange's shift applies.
        val grade = ColorGrade().withHsl(HslBand.ORANGE, HslShift(saturation = -1f))
        val amber = graded(grade, 1f, 0.75f, 0f)

        val spread = amber.max() - amber.min()
        assertEquals(0.5f, spread, 1e-5f)
    }

    @Test
    fun saturationMinusOneIsLuma() {
        val pixel = graded(grade(Adjustment.SATURATION to -1f), 0.9f, 0.3f, 0.1f)
        val luma = ColorMath.luma(0.9f, 0.3f, 0.1f)

        assertColour(floatArrayOf(luma, luma, luma), pixel, 1e-6f)
    }

    @Test
    fun curves_masterPointLiftsMidGrey() {
        val lifted = ColorGrade(curves = ToneCurves(master = listOf(CurvePoint(0f, 0f), CurvePoint(0.5f, 0.75f), CurvePoint(1f, 1f))))

        assertEquals(0.75f, graded(lifted, 0.5f), 1f / 255)
    }

    @Test
    fun curves_redOnlyTouchesRed() {
        val red = ColorGrade(curves = ToneCurves(red = listOf(CurvePoint(0f, 0f), CurvePoint(0.5f, 0.8f), CurvePoint(1f, 1f))))
        val pixel = graded(red, 0.5f, 0.5f, 0.5f)

        assertTrue(pixel[0] > 0.75f, pixel.toList().toString())
        assertEquals(0.5f, pixel[1], 1e-6f)
        assertEquals(0.5f, pixel[2], 1e-6f)
    }

    @Test
    fun filter_halfIntensityIsHalfway() {
        val mono = assertNotNull(BuiltInLooks.lut("mono"))
        val half = graded(ColorGrade(filter = FilterChoice.builtin("mono", intensity = 0.5f)), 1f, 0f, 0f, lut = mono)
        val luma = ColorMath.luma(1f, 0f, 0f)

        assertColour(floatArrayOf((1f + luma) / 2, luma / 2, luma / 2), half, 1e-4f)
    }

    @Test
    fun preparedGrade_dropsTheLookWhenOff() {
        val mono = assertNotNull(BuiltInLooks.lut("mono"))

        assertNull(PreparedGrade.of(ColorGrade(), mono).lut)
        assertNull(PreparedGrade.of(ColorGrade(filter = FilterChoice.builtin("mono", 0f)), mono).lut)
        assertTrue(PreparedGrade.of(ColorGrade(filter = FilterChoice.builtin("mono", 0f)), mono).isIdentity)
        assertNotNull(PreparedGrade.of(ColorGrade(filter = FilterChoice.builtin("mono")), mono).lut)
        assertTrue(PreparedGrade.of(ColorGrade(filter = FilterChoice.lut("gone")), null).isIdentity, "a missing LUT renders as none")
    }

    @Test
    fun vignette_darkensCornersOnly() {
        val darker = grade(Adjustment.VIGNETTE to -1f)

        assertEquals(0.1f, graded(darker, 0.5f, 0.5f, 0.5f, x = 0f, y = 0f)[0], 1e-6f)
        assertEquals(0.1f, graded(darker, 0.5f, 0.5f, 0.5f, x = 1f, y = 1f)[0], 1e-6f)
        assertEquals(0.5f, graded(darker, 0.5f, 0.5f, 0.5f, x = 0.5f, y = 0.5f)[0], 1e-6f)
        assertEquals(0.9f, graded(grade(Adjustment.VIGNETTE to 1f), 0.5f, 0.5f, 0.5f, x = 0f, y = 1f)[0], 1e-6f)
    }

    @Test
    fun extremeGradesStayInRange() {
        val mono = assertNotNull(BuiltInLooks.lut("mono"))
        val wild = listOf(CurvePoint(0f, 1f), CurvePoint(0.3f, 0f), CurvePoint(0.6f, 1f), CurvePoint(1f, 0f))
        val grades = listOf(1f, -1f).map { sign ->
            val adjustments = Adjustment.entries.fold(Adjustments()) { acc, a -> acc.with(a, sign) }
            HslBand.entries.fold(ColorGrade(adjustments = adjustments)) { acc, band -> acc.withHsl(band, HslShift(sign, sign, sign)) }
                .copy(curves = ToneCurves(master = wild, blue = wild), filter = FilterChoice.builtin("mono", 0.7f))
        }
        val random = Random(11)
        val colours = listOf(
            floatArrayOf(0f, 0f, 0f), floatArrayOf(1f, 1f, 1f), floatArrayOf(1f, 0f, 0f),
            floatArrayOf(1f, 1f, 0.99999994f), floatArrayOf(0f, 0f, 1.1920929e-7f),
        ) + List(200) { floatArrayOf(random.nextFloat(), random.nextFloat(), random.nextFloat()) }

        for (grade in grades) for (colour in colours) for ((x, y) in listOf(0f to 0f, 0.5f to 0.5f)) {
            val pixel = graded(grade, colour[0], colour[1], colour[2], x, y, lut = mono)
            pixel.forEach { assertTrue(!it.isNaN() && it in 0f..1f, "${colour.toList()} → ${pixel.toList()}") }
        }
    }

    @Test
    fun sharpen_zeroIsNoChange_andBrightensAPeak() {
        val pixel = floatArrayOf(0.8f, 0.8f, 0.8f)
        ColorMath.sharpen(pixel, neighbourhoodLuma = 0.5f, amount = 0f)
        assertColour(floatArrayOf(0.8f, 0.8f, 0.8f), pixel, 0f)

        ColorMath.sharpen(pixel, neighbourhoodLuma = 0.5f, amount = 0.5f)
        assertColour(floatArrayOf(1.1f, 1.1f, 1.1f), pixel, 1e-6f)

        val dip = floatArrayOf(0.2f, 0.2f, 0.2f)
        ColorMath.sharpen(dip, neighbourhoodLuma = 0.5f, amount = 1f)
        assertTrue(dip[0] < 0.2f)
    }
}
