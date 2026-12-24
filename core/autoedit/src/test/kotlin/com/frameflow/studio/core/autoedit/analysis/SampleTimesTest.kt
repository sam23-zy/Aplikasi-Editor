package com.frameflow.studio.core.autoedit.analysis

import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

class SampleTimesTest {

    @Test
    fun keyFramesAreKeptUpToTheBudget() {
        val keys = List(100) { it * 500_000L }

        val chosen = SampleTimes.choose(keys, 50_000_000L)

        val kept = chosen.filter { it.keyFrame }
        assertEquals(SampleTimes.MAX_KEY_FRAMES, kept.size)
        assertEquals(0L, kept.first().atUs)
        assertTrue(kept.all { it.atUs in keys })
        val steps = kept.zipWithNext { a, b -> keys.indexOf(b.atUs) - keys.indexOf(a.atUs) }
        assertTrue(steps.max() - steps.min() <= 1, "unevenly spread: $steps")
        assertTrue(chosen.none { !it.keyFrame }, "no gap is wide enough to fill")
    }

    @Test
    fun keyFramesAreSortedAndKeptInsideTheVideo() {
        val chosen = SampleTimes.choose(listOf(3_000_000L, 0L, 3_000_000L, -40_000L, 5_000_000L, 9_000_000L), 5_000_000L)

        assertEquals(listOf(0L, 3_000_000L), chosen.map { it.atUs })
        assertTrue(chosen.all { it.keyFrame })
    }

    @Test
    fun wideGapsAreFilledEveryTwoSeconds() {
        val chosen = SampleTimes.choose(listOf(0L, 10_000_000L), 10_000_000L)

        assertEquals(
            listOf(0L to true, 2_000_000L to false, 4_000_000L to false, 6_000_000L to false, 8_000_000L to false),
            chosen.map { it.atUs to it.keyFrame },
        )
        val late = SampleTimes.choose(listOf(5_000_000L, 6_000_000L), 7_000_000L)
        assertEquals(
            listOf(0L to false, 2_000_000L to false, 4_000_000L to false, 5_000_000L to true, 6_000_000L to true),
            late.map { it.atUs to it.keyFrame },
        )
    }

    @Test
    fun twoHourVideoStaysWithinTheBudget() {
        val keys = List(7200) { it * 1_000_000L }

        val chosen = SampleTimes.choose(keys, 7_200_000_000L)

        assertTrue(chosen.size <= SampleTimes.MAX_KEY_FRAMES + SampleTimes.MAX_EXTRA, "${chosen.size} samples")
        assertEquals(SampleTimes.MAX_KEY_FRAMES, chosen.count { it.keyFrame })
        assertEquals(SampleTimes.MAX_EXTRA, chosen.count { !it.keyFrame })
        assertEquals(chosen.sortedBy { it.atUs }, chosen)
        assertEquals(chosen.size, chosen.map { it.atUs }.toSet().size)
        val extras = chosen.filter { !it.keyFrame }.map { it.atUs }
        assertTrue(extras.first() < 600_000_000L && extras.last() > 6_600_000_000L, "extras bunched: $extras")
    }

    @Test
    fun noKeyFramesStillSamplesTheVideo() {
        val chosen = SampleTimes.choose(emptyList(), 6_000_000L)

        assertEquals(listOf(0L, 2_000_000L, 4_000_000L), chosen.map { it.atUs })
        assertTrue(chosen.none { it.keyFrame })
        assertEquals(listOf(0L), SampleTimes.choose(emptyList(), 1_000_000L).map { it.atUs })
        assertEquals(listOf(0L), SampleTimes.choose(emptyList(), 0L).map { it.atUs })
    }
}
