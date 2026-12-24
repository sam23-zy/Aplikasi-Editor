package com.frameflow.studio.core.autoedit.analysis

import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

class FrameMeasureTest {

    @Test
    fun flatGreyHasNoSharpnessContrastOrColour() {
        val metrics = FrameMeasure.measure(solid(0xFF808080.toInt()), W, H)

        assertEquals(0f, metrics.sharpness)
        assertEquals(0f, metrics.contrast, 1e-6f)
        assertTrue(metrics.colourfulness < 1e-6f, "colourfulness ${metrics.colourfulness}")
        assertEquals(0f, metrics.clipped)
        assertTrue(metrics.hueHistogram.all { it == 0f })
        assertEquals(16, metrics.lumaHistogram.size)
        assertEquals(1f, metrics.lumaHistogram[8], 1e-6f)
    }

    @Test
    fun checkerboardIsSharperThanItsBlur() {
        val checker = IntArray(W * H) { i -> if ((i % W + i / W) % 2 == 0) BLACK else WHITE }
        val blurred = IntArray(W * H) { i ->
            val x = i % W
            val y = i / W
            var sum = 0
            for (dy in 0..1) for (dx in 0..1) sum += checker[minOf(y + dy, H - 1) * W + minOf(x + dx, W - 1)] and 0xFF
            grey(sum / 4)
        }

        val sharp = FrameMeasure.measure(checker, W, H).sharpness
        val soft = FrameMeasure.measure(blurred, W, H).sharpness

        assertTrue(sharp > 10 * soft, "checkerboard $sharp, blurred $soft")
        assertTrue(sharp > 1f, "checkerboard $sharp")
    }

    @Test
    fun saturatedColoursAreColourful() {
        val frame = IntArray(W * H) { i -> if (i % W < W / 2) RED else GREEN }

        val metrics = FrameMeasure.measure(frame, W, H)

        assertTrue(metrics.colourfulness > 0.3f, "colourfulness ${metrics.colourfulness}")
        assertEquals(12, metrics.hueHistogram.size)
        assertEquals(0.5f, metrics.hueHistogram[0], 0.01f)
        assertEquals(0.5f, metrics.hueHistogram[4], 0.01f)
    }

    @Test
    fun blackAndWhiteAreClipped() {
        assertEquals(1f, FrameMeasure.measure(solid(BLACK), W, H).clipped)
        assertEquals(1f, FrameMeasure.measure(solid(WHITE), W, H).clipped)
        assertEquals(0f, FrameMeasure.measure(solid(0xFF808080.toInt()), W, H).clipped)
    }

    @Test
    fun identicalFramesShowNoMotionAndNoiseDoes() {
        val random = Random(3)
        val a = FloatArray(W * H) { random.nextFloat() }
        val b = FloatArray(W * H) { random.nextFloat() }

        assertEquals(0f, FrameMeasure.motion(a, a))
        assertTrue(FrameMeasure.motion(a, b) > 0.2f, "motion ${FrameMeasure.motion(a, b)}")
    }

    @Test
    fun lumaDownscalesByAreaAverage() {
        val frame = intArrayOf(grey(0), grey(0), grey(255), grey(255), grey(0), grey(0), grey(255), grey(255))

        val luma = FrameMeasure.luma(frame, 4, 2, 2, 1)

        assertEquals(2, luma.size)
        assertEquals(0f, luma[0], 0.01f)
        assertEquals(1f, luma[1], 0.01f)
    }

    @Test
    fun distanceIsZeroForTheSameFrameAndOneForRedAgainstBlue() {
        val red = FrameMeasure.measure(solid(RED), W, H)
        val blue = FrameMeasure.measure(solid(BLUE), W, H)

        assertEquals(0f, FrameMeasure.distance(red, red))
        assertEquals(1f, FrameMeasure.distance(red, blue), 1e-5f)
    }

    @Test
    fun loudnessAtUsesTheWindowAroundTheTime() {
        val analysis = MediaAnalysis(durationUs = 1_000_000, samples = emptyList(), loudnessDb = listOf(-10f, -20f, -30f))

        assertEquals(-10f, analysis.loudnessAt(0))
        assertEquals(-20f, analysis.loudnessAt(260_000))
        assertEquals(-30f, analysis.loudnessAt(9_000_000))
        assertEquals(null, MediaAnalysis(durationUs = 1, samples = emptyList()).loudnessAt(0))
    }

    private fun solid(argb: Int) = IntArray(W * H) { argb }

    private companion object {
        const val W = 64
        const val H = 36
        const val BLACK = 0xFF000000.toInt()
        const val WHITE = 0xFFFFFFFF.toInt()
        const val RED = 0xFFFF0000.toInt()
        const val GREEN = 0xFF00FF00.toInt()
        const val BLUE = 0xFF0000FF.toInt()

        fun grey(level: Int): Int = (0xFF shl 24) or (level shl 16) or (level shl 8) or level
    }
}
