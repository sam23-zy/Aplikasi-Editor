package com.frameflow.studio.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PartBModelTest {
    @Test
    fun keyframes_mustBeInOrderWithDistinctTimes() {
        val a = Keyframe(0, LayerPlacement())
        val b = Keyframe(1_000_000, LayerPlacement(scale = 2f))
        assertTrue(listOf(a, b).areValidKeyframes)
        assertFalse(listOf(b, a).areValidKeyframes)
        assertFalse(listOf(a, a.copy(placement = LayerPlacement(scale = 3f))).areValidKeyframes)
        assertFalse(listOf(Keyframe(-1, LayerPlacement())).areValidKeyframes)
    }

    @Test
    fun keyframes_needValidPlacements() {
        assertFalse(listOf(Keyframe(0, LayerPlacement(opacity = Float.NaN))).areValidKeyframes)
    }

    @Test
    fun keyframes_atMostFifty() {
        val fifty = List(50) { Keyframe(it * 10_000L, LayerPlacement()) }
        assertTrue(fifty.areValidKeyframes)
        assertFalse((fifty + Keyframe(600_000, LayerPlacement())).areValidKeyframes)
    }

    @Test
    fun effects_atMostThreeDistinctKinds() {
        val three = listOf(EffectChoice(EffectKind.BLUR), EffectChoice(EffectKind.VHS), EffectChoice(EffectKind.WAVE))
        assertTrue(three.areValidEffects(forPhoto = false))
        assertFalse((three + EffectChoice(EffectKind.FILM)).areValidEffects(forPhoto = false))
        assertFalse(listOf(EffectChoice(EffectKind.BLUR), EffectChoice(EffectKind.BLUR, 0.9f)).areValidEffects(forPhoto = false))
        assertFalse(listOf(EffectChoice(EffectKind.BLUR, 1.5f)).areValidEffects(forPhoto = false))
        assertFalse(listOf(EffectChoice(EffectKind.BLUR, Float.NaN)).areValidEffects(forPhoto = false))
    }

    @Test
    fun effects_photosTakeOnlyTimelessKinds() {
        assertTrue(listOf(EffectChoice(EffectKind.LIGHT_LEAK)).areValidEffects(forPhoto = true))
        assertFalse(listOf(EffectChoice(EffectKind.GLITCH)).areValidEffects(forPhoto = true))
        assertEquals(7, EffectKind.entries.count { it.forPhotos })
    }

    @Test
    fun chromaKey_valuesAreZeroToOne() {
        assertTrue(ChromaKey().isValid)
        assertFalse(ChromaKey(strength = 1.2f).isValid)
        assertFalse(ChromaKey(spill = Float.NaN).isValid)
    }

    @Test
    fun mask_rejectsNaNAndSizesOutOfRange() {
        assertTrue(LayerMask(MaskShape.CIRCLE).isValid)
        assertFalse(LayerMask(MaskShape.CIRCLE, centerX = Float.NaN).isValid)
        assertFalse(LayerMask(MaskShape.RECTANGLE, width = 0.01f).isValid)
        assertFalse(LayerMask(MaskShape.LINEAR, rotationDegrees = 200f).isValid)
    }

    @Test
    fun photoText_needsWords() {
        assertTrue(PhotoText("t1", "Hello").isValid)
        assertFalse(PhotoText("t1", "  ").isValid)
        assertFalse(PhotoText("t1", "a".repeat(TextClip.MAX_TEXT + 1)).isValid)
    }

    @Test
    fun border_widthUpToTwentyPercent() {
        assertTrue(PhotoBorder(0.2f).isValid)
        assertFalse(PhotoBorder(0.25f).isValid)
    }

    @Test
    fun perspective_isWithinMinusOneToOne() {
        assertTrue(Perspective(-1f, 1f).isValid)
        assertFalse(Perspective(vertical = 1.5f).isValid)
    }

    @Test
    fun newFieldsDefaultToNothing() {
        val clip = Clip("c1", "a1", startUs = 0, sourceStartUs = 0, sourceEndUs = 1_000_000)
        assertEquals(LayerPlacement(), clip.placement)
        assertTrue(clip.keyframes.isEmpty() && clip.effects.isEmpty())
        assertEquals(null, clip.chromaKey)
        assertEquals(null, clip.mask)
        assertEquals(null, clip.reversedFrom)
        assertTrue(PhotoEdit().texts.isEmpty())
        assertTrue(PhotoEdit().perspective.isNone)
    }

    @Test
    fun cueTakesNoKeyframes() {
        val cue = TextClip("q1", 0, 1_000_000, "Hi", keyframes = listOf(Keyframe(0, LayerPlacement())))
        assertTrue(cue.isValidFor(TrackKind.TEXT))
        assertFalse(cue.isValidFor(TrackKind.CAPTIONS))
    }
}
