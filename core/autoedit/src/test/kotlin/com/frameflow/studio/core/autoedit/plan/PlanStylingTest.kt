package com.frameflow.studio.core.autoedit.plan

import com.frameflow.studio.core.autoedit.analysis.AnalysisSample
import com.frameflow.studio.core.autoedit.music.synth.Rng
import com.frameflow.studio.core.model.Adjustments
import com.frameflow.studio.core.model.Easing
import kotlin.math.abs
import kotlin.math.min
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

/** Framing, photo motion and colour correction, which templates and the AI edit's builder share. */
class PlanStylingTest {
    private val landscape = 16f / 9f
    private val portrait = 9f / 16f

    @Test
    fun fillOrFitByAspect() {
        val wide = video(width = 1920, height = 1080).asset
        val fourThree = video(width = 1440, height = 1080).asset

        assertEquals(1f, PlanStyling.fillScale(wide, landscape))
        assertEquals(4f / 3f, PlanStyling.fillScale(fourThree, landscape), 1e-4f)
        assertEquals(1f, PlanStyling.fillScale(wide, portrait), "a shape over ×1.67 away fits")
    }

    @Test
    fun rotatedPortraitVideoFillsAPortraitCanvas() {
        val sideways = video(width = 1920, height = 1080, rotation = 90).asset
        val sidewaysThreeFour = video(width = 1440, height = 1080, rotation = 90).asset

        assertEquals(1f, PlanStyling.fillScale(sideways, portrait))
        assertEquals(4f / 3f, PlanStyling.fillScale(sidewaysThreeFour, portrait), 1e-4f)
    }

    @Test
    fun photoMotionGivesKenBurnsKeyframes() {
        val fill = PlanStyling.fillScale(photo(width = 4000, height = 3000).asset, landscape)
        assertEquals(landscape / (4f / 3f), fill, 1e-4f)
        val lengthUs = 3.s
        var drifted = false

        for (zoom in listOf(1.08f, 1.12f, 1.18f)) for (zoomIn in listOf(true, false)) for (seed in 1L..4L) {
            val keys = PlanStyling.photoMotion(lengthUs, fill, zoom, zoomIn, Rng(seed))

            assertEquals(listOf(0L, lengthUs), keys.map { it.atUs })
            assertTrue(keys.all { it.easing == Easing.SMOOTH })
            val (from, to) = keys.map { it.placement.scale }
            assertEquals(if (zoomIn) fill else fill * zoom, from, 1e-4f)
            assertEquals(if (zoomIn) fill * zoom else fill, to, 1e-4f)
            val still = keys[if (zoomIn) 0 else 1].placement
            val zoomed = keys[if (zoomIn) 1 else 0].placement
            assertEquals(0.5f, still.centerX)
            assertEquals(0.5f, still.centerY)
            val limit = min(0.03f, (zoom - 1f) / 2f) + 1e-6f
            assertTrue(abs(zoomed.centerX - 0.5f) <= limit && abs(zoomed.centerY - 0.5f) <= limit, "drift $zoomed")
            if (zoomed.centerX != 0.5f || zoomed.centerY != 0.5f) drifted = true
            assertTrue(keys.all { it.placement.isValid })
        }
        assertTrue(drifted, "the zoomed end drifts")
    }

    @Test
    fun darkClipsAreLiftedAndFlatOnesGetContrast() {
        fun correct(each: (Long) -> AnalysisSample) = PlanStyling.correction(samplesOver(20.s, each))

        assertEquals(0.375f, correct { sample(it, luma = 0.2f) }.exposure, 1e-4f)
        assertEquals(-0.24f, correct { sample(it, luma = 0.8f) }.exposure, 1e-4f)
        val flat = correct { sample(it, contrast = 0.05f) }
        assertEquals(0.26f, flat.contrast, 1e-4f)
        assertEquals(0f, flat.exposure)
        assertEquals(0.1f, correct { sample(it, colour = 0.1f) }.saturation, 1e-4f)
        assertEquals(Adjustments(), correct { sample(it) })
        assertEquals(Adjustments(), PlanStyling.correction(emptyList()))
    }
}
