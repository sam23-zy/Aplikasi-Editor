package com.frameflow.studio.core.ai.speech

import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

class TranscriptTest {
    @Test
    fun pausesOfASecondAndAHalfBreakParagraphs() {
        val words = listOf(word("hello", 0, 300), word("there", 400, 700), word("next", 2_200, 2_500), word("one", 3_899, 4_000))

        val paragraphs = Transcript.paragraphs(words)

        assertEquals(listOf(Paragraph(0, "hello there"), Paragraph(2_200_000, "next one")), paragraphs)
    }

    @Test
    fun paragraphsStartWithTheirTime() {
        val text = Transcript.text(listOf(Paragraph(12_000_000, "hello there"), Paragraph(3_723_000_000, "good night")))

        assertEquals("0:12  hello there\n\n1:02:03  good night", text)
    }

    @Test
    fun noWordsNoParagraphs() {
        assertTrue(Transcript.paragraphs(emptyList()).isEmpty())
        assertEquals("", Transcript.text(emptyList()))
    }
}
