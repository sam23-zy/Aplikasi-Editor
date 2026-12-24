package com.frameflow.studio.core.autoedit.template

import com.frameflow.studio.core.autoedit.plan.Footage
import com.frameflow.studio.core.autoedit.plan.PlanItem
import com.frameflow.studio.core.autoedit.plan.Scoring
import com.frameflow.studio.core.autoedit.plan.s
import com.frameflow.studio.core.autoedit.plan.sample
import com.frameflow.studio.core.autoedit.plan.samplesOver
import com.frameflow.studio.core.autoedit.plan.video
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

class WindowPickerTest {

    /** A video whose footage is as sharp as [sharpness] says at each sample time. */
    private fun clip(durationUs: Long, boundariesUs: List<Long> = emptyList(), sharpness: (Long) -> Float): PlanItem =
        video(durationUs = durationUs, samples = samplesOver(durationUs) { sample(it, sharpness = sharpness(it)) }, boundariesUs = boundariesUs)

    private fun footageOf(item: PlanItem): Footage = Scoring(listOf(item), motionTarget = 0.5f, soundWeight = 0f).footage(item, item.asset.durationUs)

    /** The best footage at 2–3 s, the next best at 6–7 s. */
    private val twoPeaks = clip(10.s) { at ->
        when (at) {
            in 2.s until 3.s -> 0.9f
            in 6.s until 7.s -> 0.7f
            else -> 0.2f
        }
    }

    @Test
    fun theFirstUseTakesTheBestWindow() {
        assertEquals(2.s, WindowPicker.next(footageOf(twoPeaks), 1.s, emptyList()))
    }

    @Test
    fun aReusedVideoGivesItsNextBestWindow() {
        val footage = footageOf(twoPeaks)

        val first = WindowPicker.next(footage, 1.s, emptyList())
        val second = WindowPicker.next(footage, 1.s, listOf(first until first + 1.s))

        assertEquals(2.s, first)
        assertEquals(6.s, second)
    }

    @Test
    fun whenEveryWindowIsTakenTheBestIsReused() {
        val item = clip(2.s) { at -> if (at in 500_000L until 1_500_000L) 0.9f else 0.2f }

        assertEquals(500_000L, WindowPicker.next(footageOf(item), 1.s, listOf(0L until 2.s)))
    }

    @Test
    fun windowsAvoidShotBoundaries() {
        val sharpness = { at: Long ->
            when (at) {
                in 4.s until 5.s -> 0.9f
                in 7.s until 8.s -> 0.6f
                else -> 0.2f
            }
        }
        val boundaryUs = 4_500_000L

        val unbroken = WindowPicker.next(footageOf(clip(10.s, sharpness = sharpness)), 1.s, emptyList())
        val broken = WindowPicker.next(footageOf(clip(10.s, listOf(boundaryUs), sharpness)), 1.s, emptyList())

        assertEquals(4.s, unbroken)
        assertTrue(boundaryUs !in (broken + 1) until (broken + 1.s), "the window from $broken crosses the cut")
    }

    @Test
    fun windowsStayInsideTheMedia() {
        // The best footage is in the last 0.6 s: a window still ends inside the video.
        val item = clip(3_100_000L) { at -> if (at >= 2_500_000L) 0.9f else 0.2f }
        val footage = footageOf(item)

        val first = WindowPicker.next(footage, 1.s, emptyList())
        val second = WindowPicker.next(footage, 1.s, listOf(first until first + 1.s))

        listOf(first, second).forEach { start ->
            assertTrue(start >= 0 && start + 1.s <= 3_100_000L, "a window from $start leaves the video")
            assertEquals(0L, start % 250_000L, "a window from $start is off the 0.25 s steps")
        }
    }
}
