package com.frameflow.studio.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A valid template: eight 2-beat slots at 120 BPM, 9:16, one text. */
internal val testTemplate = Template(
    id = "beat-drop",
    name = "Beat Drop",
    category = TemplateCategory.TRENDING,
    aspect = AspectRatio.Portrait9x16,
    tempoBpm = 120f,
    slots = List(8) { index ->
        TemplateSlot(beats = 2f, transition = if (index == 0) null else TemplateTransition(TransitionKind.DISSOLVE, 0.5f))
    },
    texts = listOf(TemplateText(startBeat = 0f, beats = 4f, text = "TITLE")),
)

class TemplateTest {
    private val base = testTemplate

    private fun Template.withSlot(index: Int, change: (TemplateSlot) -> TemplateSlot) =
        copy(slots = slots.mapIndexed { i, slot -> if (i == index) change(slot) else slot })

    @Test
    fun theBaseTemplateIsValid() {
        assertTrue(base.isValid)
    }

    @Test
    fun lengthFollowsTheTempo() {
        assertEquals(16f, base.beats)
        assertEquals(8_000_000L, base.lengthUs())
        assertEquals(16_000_000L, base.lengthUs(60.0))
    }

    @Test
    fun mediaSlotsLeaveOutArtSlots() {
        val withCard = base.withSlot(3) { it.copy(art = OwnedMedia.backgroundUri("ink", 1080, 1920)) }

        assertEquals(8, base.mediaSlots)
        assertEquals(7, withCard.mediaSlots)
        assertTrue(withCard.isValid)
    }

    @Test
    fun aTemplateHoldsOneToSixteenSlots() {
        val slot = TemplateSlot(beats = 1f)
        assertFalse(base.copy(slots = emptyList(), texts = emptyList()).isValid)
        assertTrue(base.copy(slots = List(16) { slot }, texts = emptyList()).isValid)
        assertFalse(base.copy(slots = List(17) { slot }, texts = emptyList()).isValid)
        assertTrue(base.copy(slots = listOf(slot), texts = emptyList()).isValid)
    }

    @Test
    fun aTemplateNeedsAMediaSlot() {
        val card = OwnedMedia.backgroundUri("ink", 1080, 1920)
        assertFalse(base.copy(slots = base.slots.map { it.copy(art = card) }).isValid)
    }

    @Test
    fun slotBeatsComeInHalfBeats() {
        assertTrue(base.withSlot(2) { it.copy(beats = 1.5f) }.isValid)
        assertTrue(base.withSlot(2) { it.copy(beats = 0.5f) }.isValid)
        assertTrue(base.withSlot(2) { it.copy(beats = 64f) }.isValid)
        listOf(1.25f, 0f, 64.5f, -2f, Float.NaN).forEach { beats ->
            assertFalse(base.withSlot(2) { it.copy(beats = beats) }.isValid, "$beats")
        }
    }

    @Test
    fun theFirstSlotHasNoTransition() {
        assertFalse(base.withSlot(0) { it.copy(transition = TemplateTransition(TransitionKind.DISSOLVE, 1f)) }.isValid)
    }

    @Test
    fun transitionsLastAQuarterBeatToFourBeats() {
        listOf(0.25f, 4f).forEach { beats ->
            assertTrue(base.withSlot(1) { it.copy(transition = TemplateTransition(TransitionKind.ZOOM_IN, beats)) }.isValid, "$beats")
        }
        listOf(0.2f, 4.5f, Float.NaN).forEach { beats ->
            assertFalse(base.withSlot(1) { it.copy(transition = TemplateTransition(TransitionKind.ZOOM_IN, beats)) }.isValid, "$beats")
        }
    }

    @Test
    fun slotLooksAreChecked() {
        assertFalse(base.withSlot(1) { it.copy(speed = 5f) }.isValid)
        assertFalse(base.withSlot(1) { it.copy(placement = LayerPlacement(scale = 0f)) }.isValid)
        assertFalse(base.withSlot(1) { it.copy(effects = List(4) { n -> EffectChoice(EffectKind.entries[n]) }) }.isValid)
        assertTrue(base.withSlot(1) { it.copy(speed = 0.5f, motion = SlotMotion.ZOOM_IN, hint = MediaHint.PREFER_PHOTO) }.isValid)
    }

    @Test
    fun textsOnOneLaneDoNotOverlap() {
        val second = TemplateText(startBeat = 3f, beats = 2f, text = "AGAIN")
        assertFalse(base.copy(texts = base.texts + second).isValid)
        assertTrue(base.copy(texts = base.texts + second.copy(lane = 1)).isValid)
        assertTrue(base.copy(texts = base.texts + second.copy(startBeat = 4f)).isValid, "touching is fine")
    }

    @Test
    fun textLanesStayWithinSix() {
        assertTrue(base.copy(texts = listOf(base.texts.single().copy(lane = 5))).isValid)
        assertFalse(base.copy(texts = listOf(base.texts.single().copy(lane = 6))).isValid)
        assertFalse(base.copy(texts = listOf(base.texts.single().copy(lane = -1))).isValid)
    }

    @Test
    fun textsStayInsideTheTemplate() {
        assertTrue(base.copy(texts = listOf(TemplateText(startBeat = 12f, beats = 4f, text = "END"))).isValid)
        assertFalse(base.copy(texts = listOf(TemplateText(startBeat = 12f, beats = 4.5f, text = "END"))).isValid)
        assertFalse(base.copy(texts = listOf(TemplateText(startBeat = -1f, beats = 2f, text = "END"))).isValid)
        assertFalse(base.copy(texts = listOf(TemplateText(startBeat = 0f, beats = 0.2f, text = "END"))).isValid)
    }

    @Test
    fun textsAreNotBlank() {
        assertFalse(base.copy(texts = listOf(base.texts.single().copy(text = "  "))).isValid)
        assertFalse(base.copy(texts = listOf(base.texts.single().copy(text = "a".repeat(TextClip.MAX_TEXT + 1)))).isValid)
        assertFalse(base.copy(texts = listOf(base.texts.single().copy(style = TextStyle(fontId = "builtin:Bad")))).isValid)
        assertTrue(base.copy(texts = listOf(base.texts.single().copy(style = TextStyle(fontId = TextStyle.builtin("bebas"))))).isValid)
    }

    @Test
    fun overlaysAreTheAppsStickersShapesAndFrames() {
        fun with(uri: String) = base.copy(overlays = listOf(TemplateOverlay(uri = uri, startBeat = 2f, beats = 4f)))
        assertTrue(with("ff-sticker:heart").isValid)
        assertTrue(with("ff-shape:star-ffffcc00-fill").isValid)
        assertTrue(with("ff-frame:instant-1080x1920").isValid)
        assertFalse(with("ff-bg:snow-1080x1920").isValid)
        assertFalse(with("content://media/external/images/media/1").isValid)
        assertFalse(base.copy(overlays = listOf(TemplateOverlay(uri = "ff-sticker:heart", startBeat = 2f, beats = 0f))).isValid)
    }

    @Test
    fun artSlotsShowBackgrounds() {
        assertFalse(base.withSlot(2) { it.copy(art = "ff-sticker:heart") }.isValid)
        assertFalse(base.withSlot(2) { it.copy(art = "ff-bg:ink") }.isValid)
    }

    @Test
    fun soundsAndMusicAreNamedWell() {
        assertTrue(base.copy(sounds = listOf(TemplateSound("boom", beat = 4f)), music = TemplateMusic("neon-rush", startBar = 2)).isValid)
        assertFalse(base.copy(sounds = listOf(TemplateSound("Boom!", beat = 4f))).isValid)
        assertFalse(base.copy(sounds = listOf(TemplateSound("boom", beat = 17f))).isValid)
        assertFalse(base.copy(sounds = listOf(TemplateSound("boom", beat = 4f, volume = 3f))).isValid)
        assertFalse(base.copy(music = TemplateMusic("Neon")).isValid)
        assertFalse(base.copy(music = TemplateMusic("neon-rush", startBar = -1)).isValid)
    }

    @Test
    fun tempoStaysBetween40And240() {
        assertTrue(base.copy(tempoBpm = 40f).isValid)
        assertTrue(base.copy(tempoBpm = 240f).isValid)
        assertFalse(base.copy(tempoBpm = 39f).isValid)
        assertFalse(base.copy(tempoBpm = 241f).isValid)
        assertFalse(base.copy(tempoBpm = Float.NaN).isValid)
    }

    @Test
    fun namesAreOneToSixtyCharacters() {
        assertTrue(base.copy(name = "a".repeat(60)).isValid)
        assertFalse(base.copy(name = "a".repeat(61)).isValid)
        assertFalse(base.copy(name = "   ").isValid)
    }

    @Test
    fun idsAreLowercaseWords() {
        assertFalse(base.copy(id = "Beat Drop").isValid)
        assertTrue(base.copy(id = "mine-3f2a").isValid)
        assertFalse(base.copy(id = "").isValid)
        assertFalse(base.copy(id = "a".repeat(65)).isValid)
    }

    @Test
    fun coloursAreColours() {
        assertFalse(base.copy(canvasArgb = 0x80000000).isValid, "the canvas is opaque")
        assertFalse(base.copy(colors = TemplateColors(top = -1, bottom = 0xFF000000)).isValid)
    }

    @Test
    fun versionsStayKnown() {
        assertFalse(base.copy(version = 0).isValid)
        assertFalse(base.copy(version = Template.VERSION + 1).isValid)
    }
}
