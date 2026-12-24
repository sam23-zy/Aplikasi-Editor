package com.frameflow.studio.core.autoedit.analysis

import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

/**
 * A made-up 30 fps, 4 s video: frames 0–14 look like A, 15–29 like B, 30–44 like C, 45–59 like
 * D, then 60–90 fade evenly from D to E, which holds to the end.
 */
class SceneCutsTest {
    private val fps = 30.0
    private val lengthUs = 4_000_000L

    private fun look(lumaBin: Int, hueBin: Int) = FrameMetrics(
        meanLuma = (lumaBin + 0.5f) / 16,
        contrast = 0.1f,
        sharpness = 0.02f,
        colourfulness = 0.2f,
        clipped = 0f,
        lumaHistogram = List(16) { if (it == lumaBin) 1f else 0f },
        hueHistogram = List(12) { if (it == hueBin) 1f else 0f },
    )

    private val a = look(2, 0)
    private val b = look(5, 3)
    private val c = look(9, 6)
    private val d = look(12, 8)
    private val e = look(3, 10)

    private fun blend(from: FrameMetrics, to: FrameMetrics, t: Float) = from.copy(
        lumaHistogram = from.lumaHistogram.zip(to.lumaHistogram) { x, y -> x + (y - x) * t },
        hueHistogram = from.hueHistogram.zip(to.hueHistogram) { x, y -> x + (y - x) * t },
    )

    private fun frame(index: Long): FrameMetrics = when {
        index < 15 -> a
        index < 30 -> b
        index < 45 -> c
        index < 60 -> d
        index < 90 -> blend(d, e, (index - 60) / 30f)
        else -> e
    }

    private fun frameAt(atUs: Long) = Math.round(atUs * fps / 1_000_000)

    /** The coarse samples and their partners, as the finder reads them. */
    private fun series(fromUs: Long = 0): List<TimedFrame> = SceneCuts.coarseTimes(fromUs, lengthUs, emptyList())
        .flatMap { listOf(it, it + SampleTimes.PARTNER_US) }
        .filter { it < lengthUs }
        .map { TimedFrame(it, frame(frameAt(it))) }

    private val probe = FrameProbe { index -> frame(index) }

    @Test
    fun findsHardCutsToTheFrame() {
        val cuts = SceneCuts.find(series(), fps, probe, onProgress = {}, isActive = { true })

        assertEquals(listOf(500_000L, 1_000_000L, 1_500_000L), cuts)
    }

    @Test
    fun gradualFadeIsNoCut() {
        val fade = series(fromUs = 1_600_000)
        val distances = fade.zipWithNext { x, y -> FrameMeasure.distance(x.metrics, y.metrics) }
        assertTrue(distances.any { it > ShotBoundaries.threshold(distances) }, "the fade makes no candidate, so this proves nothing")

        val cuts = SceneCuts.find(fade, fps, probe, onProgress = {}, isActive = { true })

        assertEquals(emptyList(), cuts)
    }

    @Test
    fun progressReachesOne() {
        val progress = mutableListOf<Float>()

        SceneCuts.find(series(), fps, probe, onProgress = { progress += it }, isActive = { true })

        assertEquals(1f, progress.last())
        assertEquals(progress.sorted(), progress)
        assertTrue(progress.all { it in 0f..1f })
        val still = mutableListOf<Float>()
        SceneCuts.find(listOf(TimedFrame(0, a), TimedFrame(500_000, a)), fps, probe, onProgress = { still += it }, isActive = { true })
        assertEquals(listOf(1f), still)
    }

    @Test
    fun stopsWhenNoLongerActive() {
        var probes = 0
        val counting = FrameProbe { index -> probes++; frame(index) }
        val everything = SceneCuts.find(series(), fps, FrameProbe { frame(it) }, onProgress = {}, isActive = { true })

        val cuts = SceneCuts.find(series(), fps, counting, onProgress = {}, isActive = { probes < 3 })

        assertEquals(3, probes)
        assertTrue(cuts.size < everything.size && everything.containsAll(cuts), "$cuts of $everything")
    }

    @Test
    fun coarseTimesCoverTheRangeEveryHalfSecond() {
        val times = SceneCuts.coarseTimes(1_000_000, 3_200_000, listOf(0, 2_100_000, 5_000_000, 3_200_000, 2_100_000))

        assertEquals(listOf(1_000_000L, 1_500_000, 2_000_000, 2_100_000, 2_500_000, 3_000_000), times)
        assertEquals(emptyList(), SceneCuts.coarseTimes(1_000_000, 1_000_000, listOf(1_000_000)))
    }

    @Test
    fun framesAndTimesMapBothWays() {
        assertEquals(500_000L, SceneCuts.timeOf(15, fps))
        assertEquals(15L, SceneCuts.frameOf(500_000, fps))
        assertEquals(1_001_000L, SceneCuts.timeOf(30, 30_000.0 / 1_001))
    }
}
