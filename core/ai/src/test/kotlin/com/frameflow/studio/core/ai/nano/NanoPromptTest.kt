package com.frameflow.studio.core.ai.nano

import com.frameflow.studio.core.autoedit.ai.EditChoices
import com.frameflow.studio.core.autoedit.ai.EditPrompt
import com.frameflow.studio.core.autoedit.ai.MediaKey
import com.frameflow.studio.core.autoedit.ai.PictureNote
import com.frameflow.studio.core.autoedit.plan.AutoEditStyle
import java.util.Locale
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Test

class NanoPromptTest {
    private val beach = MediaKey(1, 500_000)
    private val dog = MediaKey(1, 6_000_000)
    private val friends = MediaKey(2, null)
    private val notes = mapOf(beach to PictureNote("a beach at sunset", 8), friends to PictureNote("two friends smiling", 9))
    private val choices = EditChoices(description = "Our day at the beach", style = AutoEditStyle.TRAVEL, lengthS = 30)

    @Test
    fun describeAsksForTwelveWordsAndAScore() {
        val prompt = NanoPrompt.describe()

        assertTrue("12 words" in prompt, prompt)
        assertTrue("{\"d\": " in prompt && "\"s\": " in prompt, prompt)
    }

    @Test
    fun planListsPicturesWithTheirNotes() {
        val prompt = NanoPrompt.plan(nanoInput(listOf(beach, dog, friends), choices), notes, keep = setOf(beach, dog, friends))

        assertTrue("[clip 1 · 0.5 s] a beach at sunset (8)" in prompt, prompt)
        assertTrue("[clip 2 · photo] two friends smiling (9)" in prompt, prompt)
        assertTrue("[clip 1 · 6.0 s] (not described)" in prompt, prompt)
        EditPrompt.choiceLines(choices, null).forEach { assertTrue(it in prompt, it) }
        assertTrue("Our day at the beach" in prompt, prompt)
        assertTrue("Clip 1: video, 1080x1920 portrait, 12.0 s, 30 fps" in prompt, prompt)
        assertTrue("at most 12" in prompt, prompt)
        assertFalse("focus" in prompt.lowercase(Locale.ROOT), "Nano places nothing")
        assertFalse("effect" in prompt.lowercase(Locale.ROOT), "Nano adds no effects")
    }

    @Test
    fun picturesNotKeptAreLeftOut() {
        val prompt = NanoPrompt.plan(nanoInput(listOf(beach, dog, friends), choices), notes, keep = setOf(friends))

        assertFalse("[clip 1 ·" in prompt, prompt)
        assertTrue("[clip 2 · photo] two friends smiling (9)" in prompt, prompt)
        assertTrue("Clip 1: video" in prompt, "a clip without pictures is still named")
    }

    @Test
    fun nanoNumbersUseADot() {
        val before = Locale.getDefault()
        Locale.setDefault(Locale.forLanguageTag("id-ID"))
        try {
            val prompt = NanoPrompt.plan(nanoInput(listOf(beach, dog, friends), choices), notes, keep = setOf(beach, dog, friends))

            assertTrue("0.5 s" in prompt, prompt)
            assertFalse("0,5" in prompt, prompt)
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test
    fun onlyWhatThePersonLeftOpenIsAsked() {
        val chosen = NanoPrompt.plan(nanoInput(listOf(beach), choices), notes, keep = setOf(beach))
        val open = NanoPrompt.plan(nanoInput(listOf(beach), EditChoices()), notes, keep = setOf(beach))

        assertFalse("STYLE:" in chosen, "the person chose the style")
        assertTrue("ASPECT:" in chosen && "MUSIC:" in chosen, chosen)
        assertTrue("STYLE:" in open && "travel:" in open, open)
        assertTrue("Tracks:" in open, open)
    }

    @Test
    fun aRetryAsksForADifferentVersion() {
        val prompt = NanoPrompt.plan(nanoInput(listOf(beach), choices, previous = "A calm walk on the beach."), notes, keep = setOf(beach))

        assertTrue("Last time you made: A calm walk on the beach." in prompt, prompt)
        assertTrue("clearly different version" in prompt, prompt)
    }
}
