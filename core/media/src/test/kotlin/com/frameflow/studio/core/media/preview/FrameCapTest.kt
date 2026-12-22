package com.frameflow.studio.core.media.preview

import kotlin.math.roundToLong
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

class FrameCapTest {
    /** Presentation times of [count] frames at [fps], rounded to whole microseconds as files store them. */
    private fun frames(fps: Double, count: Int, startUs: Long = 0, jitterUs: (Int) -> Long = { 0 }): List<Long> =
        List(count) { startUs + (it * 1_000_000.0 / fps).roundToLong() + jitterUs(it) }

    private fun kept(cap: FrameCap, times: List<Long>): List<Long> = times.filter(cap::keep)

    @Test
    fun thirtyToTwentyFourKeepsFourOfEveryFive() {
        val kept = kept(FrameCap(24), frames(30.0, 60))

        assertEquals(48, kept.size)
        // Never two frames closer than the footage's own step, never a gap wider than two of them.
        kept.zipWithNext { a, b -> assertTrue(b - a in 33_333..66_667, "gap ${b - a}") }
    }

    @Test
    fun thirtyToTwentyFiveKeepsFiveOfEverySix() {
        assertEquals(50, kept(FrameCap(25), frames(30.0, 60)).size)
    }

    @Test
    fun sixtyToThirtyKeepsEveryOtherFrame_evenWhenTimesWobble() {
        val wobbly = frames(60.0, 120) { if (it % 2 == 0) 1_500 else -1_500 }

        val kept = kept(FrameCap(30), wobbly)

        assertEquals(60, kept.size)
        assertEquals(wobbly.filterIndexed { i, _ -> i % 2 == 0 }, kept)
    }

    @Test
    fun sixtyToTwentyFourKeepsTwoOfEveryFive() {
        assertEquals(48, kept(FrameCap(24), frames(60.0, 120)).size)
    }

    @Test
    fun footageAtTheRateKeepsEveryFrame() {
        for (fps in listOf(24, 25, 30, 50, 60)) {
            val times = frames(fps.toDouble(), fps * 4)
            assertEquals(times, kept(FrameCap(fps), times), "$fps fps")
        }
        val ntsc = frames(30_000 / 1_001.0, 120)
        assertEquals(ntsc, kept(FrameCap(30), ntsc))
    }

    @Test
    fun slowerFootageKeepsEveryFrame() {
        val times = frames(24.0, 96)

        assertEquals(times, kept(FrameCap(30), times))
        assertEquals(times, kept(FrameCap(60), times))
    }

    @Test
    fun eachClipCountsFromItsOwnFirstFrame() {
        val first = frames(30.0, 60)
        // The next clip starts where the first clip's grid would put its first two frames in one slot.
        val next = frames(30.0, 2, startUs = 2_035_417)
        val cap = FrameCap(24)
        val carriedOn = FrameCap(24)
        kept(cap, first)
        kept(carriedOn, first)

        cap.reset()

        assertEquals(next, kept(cap, next))
        assertEquals(listOf(next.first()), kept(carriedOn, next))
    }

    @Test
    fun aFrameThatGoesBackInTimeIsDropped() {
        val cap = FrameCap(30)

        assertTrue(cap.keep(100_000))
        assertTrue(cap.keep(133_333))
        assertEquals(false, cap.keep(120_000))
        assertTrue(cap.keep(166_667))
    }
}
