package com.frameflow.studio.core.autoedit.ai

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PictureNotesTest {
    @Test
    fun readsDescriptionAndScore() {
        assertEquals(PictureNote("a beach at sunset", 8), PictureNotes.read("""{"d": "a beach at sunset", "s": 8}"""))
        assertEquals(PictureNote("a beach at sunset", 8), PictureNotes.read("```json\n{\"d\": \"a beach at sunset\", \"s\": 8}\n```"))
    }

    @Test
    fun scoreIsReadFromTextAndClamped() {
        assertEquals(7, PictureNotes.read("""{"d": "two friends laughing", "s": "7/10"}""")?.score)
        assertEquals(7, PictureNotes.read("""{"d": "two friends laughing", "s": "7"}""")?.score)
        assertEquals(10, PictureNotes.read("""{"d": "two friends laughing", "s": 14}""")?.score)
        assertEquals(0, PictureNotes.read("""{"d": "a blurred floor", "s": -3}""")?.score)
    }

    @Test
    fun longDescriptionsAreCutToTwelveWords() {
        val words = (1..20).joinToString(" ") { "word$it" }

        val note = PictureNotes.read("""{"d": "$words", "s": 5}""")

        assertEquals((1..12).joinToString(" ") { "word$it" }, note?.description)
    }

    @Test
    fun notJsonIsNoNote() {
        assertNull(PictureNotes.read("A beach at sunset, 8 out of 10."))
        assertNull(PictureNotes.read("""{"d": "no score"}"""))
        assertNull(PictureNotes.read("""{"s": 4}"""))
    }
}
