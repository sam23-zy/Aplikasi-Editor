package com.frameflow.studio.core.media.edit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReversePlanTest {
    /** Every frame time each pass keeps, the passes in order and each pass's frames last first. */
    private fun emitted(passes: List<ReversePass>, times: LongArray): List<Long> =
        passes.flatMap { pass -> times.filter { it in pass.keepFromUs..pass.keepToUs }.sortedDescending() }

    private fun frames(fromUs: Long, toUs: Long, fps: Int = 30): LongArray {
        val first = (fromUs * fps + 999_999) / 1_000_000
        return generateSequence(first) { it + 1 }.map { it * 1_000_000 / fps }.takeWhile { it < toUs }.toList().toLongArray()
    }

    private val threeSeconds = frames(0, 3_000_000)
    private val everySecond = longArrayOf(0, 1_000_000, 2_000_000)

    @Test
    fun passes_giveEveryFrameOnceLastFirst() {
        val passes = ReversePlan.passes(threeSeconds, everySecond, maxFrames = 16)

        assertEquals(threeSeconds.sortedDescending(), emitted(passes, threeSeconds))
    }

    @Test
    fun passes_neverHoldMoreThanMaxFrames() {
        val passes = ReversePlan.passes(threeSeconds, everySecond, maxFrames = 16)

        for (pass in passes) assertTrue("$pass", threeSeconds.count { it in pass.keepFromUs..pass.keepToUs } <= 16)
    }

    @Test
    fun passes_neverSpanTwoGroups() {
        val passes = ReversePlan.passes(threeSeconds, everySecond, maxFrames = 64)

        for (pass in passes) {
            val group = everySecond.last { it <= pass.keepFromUs }
            assertTrue("$pass", everySecond.none { it > group && it <= pass.keepToUs })
        }
        assertEquals(3, passes.size)
    }

    @Test
    fun passes_seekToTheirGroupsSync() {
        val passes = ReversePlan.passes(threeSeconds, everySecond, maxFrames = 16)

        for (pass in passes) assertEquals("$pass", everySecond.last { it <= pass.keepFromUs }, pass.seekUs)
        assertEquals(listOf(2_000_000L, 1_000_000L, 0L), passes.map { it.seekUs }.distinct())
    }

    @Test
    fun passes_sortBFrameTimes() {
        // I P B B P B B …: each P is shown after the two B frames that come after it.
        val shown = frames(0, 1_000_000)
        val decodeOrder = buildList {
            add(shown[0])
            var i = 1
            while (i < shown.size) {
                val p = minOf(i + 2, shown.size - 1)
                add(shown[p])
                for (b in i until p) add(shown[b])
                i = p + 1
            }
        }.toLongArray()
        check(decodeOrder.sorted() == shown.toList() && !decodeOrder.contentEquals(shown))

        val passes = ReversePlan.passes(decodeOrder, longArrayOf(0), maxFrames = 8)

        assertEquals(shown.sortedDescending(), emitted(passes, shown))
    }

    @Test
    fun passes_startBetweenSyncFramesSeeksEarlier() {
        val times = frames(1_100_000, 3_000_000)

        val passes = ReversePlan.passes(times, everySecond, maxFrames = 64)

        val earliest = passes.last()
        assertEquals(1_000_000L, earliest.seekUs)
        assertEquals(times.first(), earliest.keepFromUs)
        assertTrue(passes.all { it.keepFromUs >= 1_100_000 })
        assertEquals(times.sortedDescending(), emitted(passes, times))
    }

    @Test
    fun passes_splitALongGroupWithinTheBudget() {
        val times = LongArray(100) { it * 33_333L }

        val passes = ReversePlan.passes(times, longArrayOf(0), maxFrames = 16)

        assertEquals(7, passes.size)
        assertEquals(times.last(), passes.first().keepToUs)
        assertEquals(times.first(), passes.last().keepFromUs)
        assertTrue(passes.all { it.seekUs == 0L })
        assertEquals(times.sortedDescending(), emitted(passes, times))
    }

    @Test
    fun passes_ofNoFramesAreNone() {
        assertEquals(emptyList<ReversePass>(), ReversePlan.passes(LongArray(0), everySecond, maxFrames = 16))
    }

    @Test
    fun passes_framesBeforeEverySyncSeekToTheFirst() {
        // A file whose first sync comes late: its earlier frames are kept with the first group.
        val times = frames(0, 1_000_000)

        val passes = ReversePlan.passes(times, longArrayOf(100_000), maxFrames = 64)

        assertEquals(times.sortedDescending(), emitted(passes, times))
        assertTrue(passes.all { it.seekUs <= it.keepFromUs || it.seekUs == 100_000L })
    }

    @Test
    fun maxFrames_followsTheBudget() {
        assertEquals(16, ReversePlan.maxFrames(1920, 1080))
        assertEquals(4, ReversePlan.maxFrames(3840, 2160))
        assertEquals(64, ReversePlan.maxFrames(160, 90))
        assertEquals(2, ReversePlan.maxFrames(7680, 4320))
    }
}
