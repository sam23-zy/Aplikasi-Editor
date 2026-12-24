package com.frameflow.studio.core.ai.speech

import com.frameflow.studio.core.model.Cue
import com.frameflow.studio.core.model.Srt
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

class CaptionCuesTest {
    @Test
    fun aPauseStartsANewCue() {
        val cues = CaptionCues.group(listOf(word("hello", 0, 300), word("there", 300, 600), word("friend", 1_200, 1_500)))

        assertEquals(listOf("hello there", "friend"), cues.map { it.text })
        assertEquals(0L, cues[0].startUs)
        assertEquals(1_200_000L, cues[1].startUs)
    }

    @Test
    fun aShorterPauseKeepsTheCue() {
        val cues = CaptionCues.group(listOf(word("hello", 0, 300), word("there", 300, 600), word("friend", 1_199, 1_500)))

        assertEquals(listOf("hello there friend"), cues.map { it.text })
    }

    @Test
    fun sevenWordsFillACue() {
        val words = List(9) { word("w$it", it * 200L, it * 200L + 200) }

        val cues = CaptionCues.group(words)

        assertEquals(listOf(7, 2), cues.map { it.text.split(" ").size })
    }

    @Test
    fun fortyTwoCharactersFillACue() {
        val words = List(5) { word("wonderful", it * 300L, it * 300L + 300) }

        val cues = CaptionCues.group(words)

        assertEquals(listOf("wonderful wonderful wonderful wonderful", "wonderful"), cues.map { it.text })
        assertTrue(cues.all { it.text.length <= CaptionCues.MAX_CHARS })
    }

    @Test
    fun aSentenceEndStartsANewCue() {
        val cues = CaptionCues.group(listOf(word("Hi.", 0, 300), word("Is", 300, 500), word("it", 500, 700), word("you?", 700, 900), word("Yes!", 900, 1_200)))

        assertEquals(listOf("Hi.", "Is it you?", "Yes!"), cues.map { it.text })
    }

    @Test
    fun aLongCueIsSplitAtThreeAndAHalfSeconds() {
        val words = List(5) { word("slow$it", it * 1_000L, it * 1_000L + 1_000) }

        val cues = CaptionCues.group(words)

        assertEquals(listOf(Cue(0, 3_000_000, "slow0 slow1 slow2"), Cue(3_000_000, 5_000_000, "slow3 slow4")), cues)
    }

    @Test
    fun shortCuesStretchIntoTheGapButNeverOverlap() {
        val close = CaptionCues.group(listOf(word("Yes.", 0, 200), word("no", 500, 700)))
        val far = CaptionCues.group(listOf(word("Yes.", 0, 200), word("no", 2_200, 2_400)))

        assertEquals(500_000L, close[0].endUs)
        assertEquals(600_000L, far[0].endUs)
        assertEquals(2_800_000L, far[1].endUs, "the last cue lasts the least too")
    }

    @Test
    fun noWordsNoCues() {
        assertTrue(CaptionCues.group(emptyList()).isEmpty())
        assertTrue(CaptionCues.group(listOf(word("  ", 0, 300))).isEmpty())
    }

    @Test
    fun atMostTheCuesAFileHolds() {
        val words = List(Srt.MAX_CUES + 10) { word("Go.", it * 1_000L, it * 1_000L + 300) }

        assertEquals(Srt.MAX_CUES, CaptionCues.group(words).size)
    }
}
