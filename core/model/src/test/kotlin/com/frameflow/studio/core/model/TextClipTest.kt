package com.frameflow.studio.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TextClipTest {
    private val text = TextClip("t1", startUs = 0, durationUs = TextClip.DEFAULT_US, text = "Text")

    @Test
    fun defaultsAreValid() {
        assertTrue(TextStyle().isValid)
        assertTrue(TextStyle.CAPTION_DEFAULT.isValid)
        assertTrue(TextAnimation().isValid)
        assertTrue(LayerPlacement().isValid)
        assertTrue(CaptionStyle().isValid)
        assertTrue(text.isValidFor(TrackKind.TEXT))
        assertTrue(text.isValidFor(TrackKind.CAPTIONS))
    }

    @Test
    fun textsBelongOnlyToTextAndCaptionTracks() {
        for (kind in listOf(TrackKind.MAIN, TrackKind.OVERLAY, TrackKind.AUDIO)) {
            assertFalse(text.isValidFor(kind), "$kind")
        }
    }

    @Test
    fun fontIdsAreChecked() {
        assertFalse(TextStyle(fontId = "evil:x").isValid)
        assertFalse(TextStyle(fontId = "font:").isValid)
        assertFalse(TextStyle(fontId = "font:a/b").isValid)
        assertFalse(TextStyle(fontId = "system:comic").isValid)
        assertTrue(TextStyle(fontId = "font:a_b-1").isValid)
        assertTrue(TextStyle(fontId = TextStyle.font("x9")).isValid)
        assertTrue(TextStyle.SYSTEM_FONTS.all { TextStyle(fontId = "system:$it").isValid })
        assertEquals(9, TextStyle.SYSTEM_FONTS.size)
    }

    @Test
    fun cueLengthIsCountedInCodePoints() {
        val emoji = "\uD83D\uDE00"
        val cue = text.copy(text = emoji.repeat(300))

        assertTrue(cue.isValidFor(TrackKind.CAPTIONS))
        assertFalse(cue.copy(text = emoji.repeat(301)).isValidFor(TrackKind.CAPTIONS))
        assertTrue(text.copy(text = "a".repeat(500)).isValidFor(TrackKind.TEXT))
        assertFalse(text.copy(text = "a".repeat(501)).isValidFor(TrackKind.TEXT))
    }

    @Test
    fun timesStyleAndAnimationAreChecked() {
        assertFalse(text.copy(durationUs = MIN_CLIP_US - 1).isValidFor(TrackKind.TEXT))
        assertFalse(text.copy(durationUs = MAX_ITEM_US + 1).isValidFor(TrackKind.TEXT))
        assertFalse(text.copy(startUs = -1).isValidFor(TrackKind.TEXT))
        assertFalse(text.copy(style = TextStyle(size = 0.5f)).isValidFor(TrackKind.TEXT))
        assertFalse(text.copy(style = TextStyle(letterSpacing = Float.NaN)).isValidFor(TrackKind.TEXT))
        assertFalse(text.copy(style = TextStyle(outlineWidth = 0.31f)).isValidFor(TrackKind.TEXT))
        assertFalse(text.copy(animation = TextAnimation(enterUs = 50_000)).isValidFor(TrackKind.TEXT))
        assertFalse(text.copy(animation = TextAnimation(exitUs = 2_000_001)).isValidFor(TrackKind.TEXT))
        assertFalse(text.copy(placement = LayerPlacement(scale = 20f)).isValidFor(TrackKind.TEXT))
        assertEquals(text.startUs + text.durationUs, text.endUs)
    }

    @Test
    fun placementRanges() {
        assertFalse(LayerPlacement(scale = 20f).isValid)
        assertFalse(LayerPlacement(scale = 0.01f).isValid)
        assertFalse(LayerPlacement(centerX = 2f).isValid)
        assertFalse(LayerPlacement(centerY = -0.6f).isValid)
        assertFalse(LayerPlacement(opacity = Float.NaN).isValid)
        assertFalse(LayerPlacement(rotationDegrees = 800f).isValid)
        assertEquals(
            LayerPlacement(centerX = 1.5f, centerY = -0.5f, scale = 10f, rotationDegrees = -720f, opacity = 1f),
            LayerPlacement(centerX = 3f, centerY = -2f, scale = 20f, rotationDegrees = -900f, opacity = 2f).clamped(),
        )
        assertEquals(LayerPlacement(), LayerPlacement(opacity = Float.NaN).clamped())
    }

    @Test
    fun captionPositionsHaveDefaultOffsets() {
        assertEquals(0.08f, CaptionPosition.BOTTOM.defaultOffset)
        assertEquals(0.08f, CaptionPosition.TOP.defaultOffset)
        assertEquals(0f, CaptionPosition.MIDDLE.defaultOffset)
        assertFalse(CaptionStyle(offset = 0.31f).isValid)
        assertFalse(CaptionStyle(style = TextStyle(size = 0.01f)).isValid)
    }

    @Test
    fun transitionsLastATenthOfASecondToTwoSeconds() {
        assertEquals(21, TransitionKind.entries.size)
        assertTrue(Transition(TransitionKind.SPIN).isValid)
        assertEquals(500_000L, Transition(TransitionKind.SPIN).durationUs)
        assertFalse(Transition(TransitionKind.SPIN, 99_999).isValid)
        assertFalse(Transition(TransitionKind.SPIN, 2_000_001).isValid)
    }

    @Test
    fun trackLimits() {
        assertEquals(listOf(1, 3, 6, 6, 1), listOf(TrackKind.MAIN, TrackKind.OVERLAY, TrackKind.AUDIO, TrackKind.TEXT, TrackKind.CAPTIONS).map { it.maxTracks })
    }
}
