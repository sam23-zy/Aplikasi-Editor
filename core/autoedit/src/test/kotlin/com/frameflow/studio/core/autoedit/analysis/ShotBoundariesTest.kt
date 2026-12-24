package com.frameflow.studio.core.autoedit.analysis

import kotlin.test.assertEquals
import org.junit.Test

class ShotBoundariesTest {

    @Test
    fun jumpBetweenStillFramesIsABoundaryAtTheMidpoint() {
        val frames = listOf(
            TimedFrame(0, RED),
            TimedFrame(120_000, RED),
            TimedFrame(1_000_000, BLUE),
            TimedFrame(1_120_000, BLUE),
        )

        assertEquals(listOf(560_000L), ShotBoundaries.find(frames))
    }

    @Test
    fun everyStepCountsWhenPartnersAreStill() {
        val colours = listOf(RED, GREEN, BLUE, WHITE)
        val frames = colours.flatMapIndexed { index, colour ->
            val atUs = index * 500_000L
            listOf(TimedFrame(atUs, colour), TimedFrame(atUs + 120_000, colour))
        }

        assertEquals(listOf(310_000L, 810_000L, 1_310_000L), ShotBoundaries.find(frames))
    }

    @Test
    fun uniformlyHighChangeIsNoBoundary() {
        val a = metrics(luma = mapOf(0 to 0.5f, 1 to 0.5f), hue = mapOf(0 to 0.5f, 1 to 0.5f))
        val b = metrics(luma = mapOf(1 to 0.5f, 2 to 0.5f), hue = mapOf(1 to 0.5f, 2 to 0.5f))
        val frames = List(10) { index -> TimedFrame(index * 500_000L, if (index % 2 == 0) a else b) }

        assertEquals(0.5f, FrameMeasure.distance(a, b), 1e-5f)
        assertEquals(emptyList(), ShotBoundaries.find(frames))
    }

    @Test
    fun jumpBelowTheFloorIsNoBoundary() {
        val still = metrics(luma = mapOf(0 to 1f))
        val nudged = metrics(luma = mapOf(0 to 1f - 0.25f / 0.6f, 1 to 0.25f / 0.6f))
        val frames = listOf(
            TimedFrame(0, still),
            TimedFrame(120_000, still),
            TimedFrame(1_000_000, nudged),
            TimedFrame(1_120_000, nudged),
        )

        assertEquals(0.25f, FrameMeasure.distance(still, nudged), 1e-5f)
        assertEquals(emptyList(), ShotBoundaries.find(frames))
    }

    @Test
    fun thresholdIsTheFloorOrThreeMedians() {
        assertEquals(ShotBoundaries.MIN_DISTANCE, ShotBoundaries.threshold(listOf(0f, 0f, 0.9f)))
        assertEquals(1.5f, ShotBoundaries.threshold(listOf(0.5f, 0.5f, 0.5f)), 1e-6f)
    }

    private companion object {
        val RED = solid(0xFFFF0000.toInt())
        val GREEN = solid(0xFF00FF00.toInt())
        val BLUE = solid(0xFF0000FF.toInt())
        val WHITE = solid(0xFFFFFFFF.toInt())

        fun solid(argb: Int) = FrameMeasure.measure(IntArray(16 * 9) { argb }, 16, 9)

        fun metrics(luma: Map<Int, Float> = emptyMap(), hue: Map<Int, Float> = emptyMap()) = FrameMetrics(
            meanLuma = 0.5f,
            contrast = 0f,
            sharpness = 0f,
            colourfulness = 0f,
            clipped = 0f,
            lumaHistogram = List(16) { luma[it] ?: 0f },
            hueHistogram = List(12) { hue[it] ?: 0f },
        )
    }
}
