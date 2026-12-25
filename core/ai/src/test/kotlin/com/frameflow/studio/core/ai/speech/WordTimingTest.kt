package com.frameflow.studio.core.ai.speech

import com.frameflow.studio.core.ai.engine.HeardWord
import kotlin.test.assertEquals
import org.junit.Test

class WordTimingTest {
    private val item = SpeechItem("c1", "a1", sourceStartUs = 0, sourceEndUs = 60_000_000, timelineStartUs = 0, speed = 1f)

    @Test
    fun aWordEndsAtTheNextStartWithinASecond() {
        val heard = WordTiming.timeline(listOf(TimedText("hello", 0), TimedText("there", 400)), windowStartUs = 0, item = item)

        assertEquals(listOf(0L, 400_000L), heard.map { it.startUs })
        assertEquals(400_000L, heard[0].endUs)
        assertEquals(listOf("hello", "there"), heard.map { it.text })
    }

    @Test
    fun aGivenEndIsKept() = assertEquals(
        listOf(HeardWord("hi", 100_000, 400_000)),
        WordTiming.timeline(listOf(TimedText("hi", 100, endMs = 400), TimedText("there", 600)), windowStartUs = 0, item = item).take(1),
    )

    @Test
    fun aGivenEndStaysWithinTheItemAndNotBeforeTheStart() {
        val short = item.copy(sourceEndUs = 1_000_000)

        val heard = WordTiming.timeline(listOf(TimedText("long", 500, endMs = 3_000), TimedText("odd", 800, endMs = 700)), windowStartUs = 0, item = short)

        assertEquals(listOf(HeardWord("long", 500_000, 1_000_000), HeardWord("odd", 800_000, 800_000)), heard)
    }

    @Test
    fun aLoneWordLastsBySize() {
        val heard = WordTiming.timeline(
            listOf(TimedText("hi", 0), TimedText("extraordinarily", 5_000), TimedText("hello", 10_000)),
            windowStartUs = 0,
            item = item,
        )

        assertEquals(listOf(200_000L, 800_000L, 300_000L), heard.map { it.endUs - it.startUs })
    }

    @Test
    fun itemTimeIsMappedBySpeed() {
        val fast = item.copy(timelineStartUs = 10_000_000, speed = 2f)

        val heard = WordTiming.timeline(listOf(TimedText("go", 1_000)), windowStartUs = 3_000_000, item = fast).single()

        assertEquals(12_000_000L, heard.startUs, "4 s into the item at twice the speed is 2 s after its start")
        assertEquals(12_100_000L, heard.endUs, "200 ms of sound plays in 100 ms")
    }

    @Test
    fun wordsPastTheItemAreDropped() {
        val short = item.copy(sourceStartUs = 1_000_000, sourceEndUs = 6_000_000, timelineStartUs = 20_000_000)

        val heard = WordTiming.timeline(
            listOf(TimedText("almost", 4_900), TimedText("gone", 5_000), TimedText("later", 7_000)),
            windowStartUs = 0,
            item = short,
        )

        assertEquals(listOf("almost"), heard.map { it.text })
        assertEquals(24_900_000L, heard.single().startUs)
        assertEquals(short.timelineEndUs, heard.single().endUs, "a word crossing the end stops there")
    }
}
