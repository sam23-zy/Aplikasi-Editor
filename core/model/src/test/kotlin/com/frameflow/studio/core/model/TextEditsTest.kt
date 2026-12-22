package com.frameflow.studio.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class TextEditsTest {
    private val now = 9_000L
    private val trackIds = SequentialIds("track")
    private val base = emptyDocument().appendAssets(listOf(video("v1", 30_000_000)), 3_000_000, SequentialIds("c")::newId, 1_000)
    private val title = TextClip("t1", startUs = 0, durationUs = 2_000_000, text = "Hello")

    private fun ProjectDocument.with(vararg tracks: Track) = copy(timeline = Timeline(timeline.tracks + tracks))

    @Test
    fun addText_goesOnTheTopTextLaneWithRoom() {
        val doc = base.with(
            Track("x1", TrackKind.TEXT, texts = listOf(title)),
            Track("x2", TrackKind.TEXT, texts = listOf(title.copy(id = "t2", startUs = 10_000_000))),
        )

        val added = doc.addText(TextClip("t3", 4_000_000, TextClip.DEFAULT_US, "Text"), trackIds::newId, now)

        assertEquals(listOf("t3", "t2"), added.timeline.tracks.single { it.id == "x2" }.texts.map { it.id }, "x2 is the top layer")
        assertEquals(now, added.updatedAtMillis)
    }

    @Test
    fun addText_refusesAnInvalidText() {
        assertSame(base, base.addText(TextClip("t1", 0, TextClip.DEFAULT_US, "Text", style = TextStyle(fontId = "nope")), trackIds::newId, now))
        assertEquals(500, base.addText(TextClip("t1", 0, TextClip.DEFAULT_US, "a".repeat(600)), trackIds::newId, now).timeline.texts.single().text.length)
    }

    @Test
    fun updateText_cutsTextToFiveHundredCodePoints() {
        val doc = base.with(Track("x1", TrackKind.TEXT, texts = listOf(title)))
        val emoji = "\uD83C\uDF34"

        val text = doc.updateText(title.copy(text = emoji.repeat(600)), now).timeline.texts.single().text

        assertEquals(500, text.codePointCount(0, text.length))
        assertEquals(emoji.repeat(500), text, "never half a character")
    }

    @Test
    fun updateText_keepsTimesAndRefusesAnInvalidStyle() {
        val doc = base.with(Track("x1", TrackKind.TEXT, texts = listOf(title)))

        val updated = doc.updateText(title.copy(startUs = 9_000_000, durationUs = 9_000_000, text = "New", style = TextStyle(bold = false)), now)
            .timeline.texts.single()

        assertEquals(TextClip("t1", 0, 2_000_000, "New", style = TextStyle(bold = false)), updated)
        assertSame(doc, doc.updateText(title.copy(style = TextStyle(size = 0.9f)), now))
        assertSame(doc, doc.updateText(title.copy(animation = TextAnimation(enterUs = 1)), now))
        assertSame(doc, doc.updateText(title, now), "nothing changed")
        assertSame(doc, doc.updateText(title.copy(id = "nothing"), now))
        assertEquals(10f, doc.updateText(title.copy(placement = LayerPlacement(scale = 20f)), now).timeline.texts.single().placement.scale)
    }
}
