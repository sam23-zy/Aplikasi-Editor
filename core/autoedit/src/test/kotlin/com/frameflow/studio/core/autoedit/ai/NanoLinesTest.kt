package com.frameflow.studio.core.autoedit.ai

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class NanoLinesTest {
    @Test
    fun readsHeadersAndSegments() {
        val plan = """
            TITLE: Pagi di kampung
            summary: Pagi yang tenang.
            Style: memories
            LOOK: warm
            MUSIC: paper-memories
            ASPECT: 9:16
            1 0.0 3.5 x1 cut sound | Selamat pagi
        """.trimIndent()

        val answer = assertNotNull(NanoLines.read(plan, photos = emptySet()))

        assertEquals("Pagi di kampung", answer.title)
        assertEquals("Pagi yang tenang.", answer.summary)
        assertEquals("memories", answer.style)
        assertEquals("warm", answer.look)
        assertEquals("paper-memories", answer.music)
        assertEquals("9:16", answer.aspect)
        assertEquals(
            AnswerSegment(
                clip = 1, startS = 0.0, endS = 3.5, seconds = null, speed = "1", transition = "cut", sound = true,
                text = "Selamat pagi", focusX = null, focusY = null, effect = null, motion = null,
            ),
            answer.segments.single(),
        )
    }

    @Test
    fun nanoCommaDecimalsAreRead() {
        val segment = assertNotNull(NanoLines.read("1 0,5 3,5 x0,5", photos = emptySet())).segments.single()

        assertEquals(0.5, segment.startS)
        assertEquals(3.5, segment.endS)
        assertEquals("0.5", segment.speed)
    }

    @Test
    fun dashRangesAndSecondsAreRead() {
        val segment = assertNotNull(NanoLines.read("1 10.0-14.0s dissolve", photos = emptySet())).segments.single()

        assertEquals(10.0, segment.startS)
        assertEquals(14.0, segment.endS)
        assertEquals("dissolve", segment.transition)
        assertEquals(listOf(2.0 to 6.5), NanoLines.read("- clip 3: 2s - 6.5s", emptySet())?.segments?.map { it.startS to it.endS })
    }

    @Test
    fun photoLinesTakeSeconds() {
        val segment = assertNotNull(NanoLines.read("2 3 dissolve zoom_in | Hi", photos = setOf(2))).segments.single()

        assertEquals(2, segment.clip)
        assertEquals(3.0, segment.seconds)
        assertEquals(null, segment.startS)
        assertEquals("dissolve", segment.transition)
        assertEquals("zoom_in", segment.motion)
        assertEquals("Hi", segment.text)
    }

    @Test
    fun linesThatDontParseAreSkipped() {
        val answer = assertNotNull(NanoLines.read("Sure! Here's the plan:\n```\n1 0 2.5 cut\n```", photos = emptySet()))

        assertEquals(1, answer.segments.size)
        assertNull(NanoLines.read("TITLE: Hi\nSorry, I can't plan this.", photos = emptySet()))
    }
}
