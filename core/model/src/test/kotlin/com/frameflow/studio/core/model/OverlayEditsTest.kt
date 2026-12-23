package com.frameflow.studio.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class OverlayEditsTest {
    private val now = 9_000L
    private val trackIds = SequentialIds("track")

    /** A 10 s project: one main video "c1". */
    private val base = emptyDocument().appendAssets(listOf(video("v1", 10_000_000)), 3_000_000, SequentialIds("c")::newId, 1_000)

    private fun ProjectDocument.clip(id: String) = timeline.clips.single { it.id == id }

    private fun ProjectDocument.overlayLanes() = timeline.tracks.filter { it.kind == TrackKind.OVERLAY }

    @Test
    fun overlay_goesInAtThePlayheadCentredAtHalfSize() {
        val added = base.addOverlay(image("i1"), 2_000_000, "o1", trackIds::newId, now)

        val lane = added.overlayLanes().single()
        val clip = lane.clips.single()
        assertEquals("o1", clip.id)
        assertEquals(2_000_000L, clip.startUs)
        assertEquals(DEFAULT_OVERLAY_PLACEMENT, clip.placement)
        assertEquals(LayerPlacement(scale = 0.5f), DEFAULT_OVERLAY_PLACEMENT)
        assertEquals(now, added.updatedAtMillis)
        assertEquals(listOf("v1", "i1"), added.assets.map { it.id })
    }

    @Test
    fun photoOverlay_lastsThreeSeconds() {
        val added = base.addOverlay(image("i1"), 9_000_000, "o1", trackIds::newId, now)

        assertEquals(OVERLAY_PHOTO_US, added.clip("o1").durationUs, "past the project end too")
    }

    @Test
    fun videoOverlay_lastsItsLengthUpToTheEnd() {
        assertEquals(5_000_000L, base.addOverlay(video("v2", 8_000_000), 5_000_000, "o1", trackIds::newId, now).clip("o1").durationUs)
        assertEquals(3_000_000L, base.addOverlay(video("v2", 3_000_000), 1_000_000, "o1", trackIds::newId, now).clip("o1").durationUs)
        assertEquals(8_000_000L, base.addOverlay(video("v2", 8_000_000), 10_000_000, "o1", trackIds::newId, now).clip("o1").durationUs, "at the end it keeps its length")
    }

    @Test
    fun overlay_reusesTheProjectsAssetForTheSameUri() {
        val sameFile = video("v1", 10_000_000).copy(id = "x9")

        val added = base.addOverlay(sameFile, 2_000_000, "o1", trackIds::newId, now)

        assertEquals("v1", added.clip("o1").assetId)
        assertEquals(listOf("v1"), added.assets.map { it.id })
    }

    @Test
    fun overlay_ofAnotherFileWithAnIdInUseIsRefused() {
        assertSame(base, base.addOverlay(image("v1"), 2_000_000, "o1", trackIds::newId, now))
    }

    @Test
    fun overlay_besideThreeFullLanesIsRefused() {
        val full = base
            .addOverlay(image("i1"), 2_000_000, "o1", trackIds::newId, now)
            .addOverlay(image("i2"), 2_000_000, "o2", trackIds::newId, now)
            .addOverlay(image("i3"), 2_000_000, "o3", trackIds::newId, now)
        assertEquals(3, full.overlayLanes().size)

        assertSame(full, full.addOverlay(image("i4"), 2_000_000, "o4", trackIds::newId, now))
        assertEquals(4, full.addOverlay(image("i4"), 6_000_000, "o4", trackIds::newId, now).timeline.clips.size - 1, "later there is room")
    }

    @Test
    fun overlay_refusesSound() {
        assertSame(base, base.addOverlay(audio("a1", 5_000_000), 2_000_000, "o1", trackIds::newId, now))
    }

    @Test
    fun effects_keepAtMostThreeDistinct() {
        val three = listOf(EffectChoice(EffectKind.BLUR), EffectChoice(EffectKind.GLITCH, 0.8f), EffectChoice(EffectKind.WAVE))

        val set = base.setClipEffects("c1", three, now)
        assertEquals(three, set.clip("c1").effects)

        assertSame(set, set.setClipEffects("c1", three + EffectChoice(EffectKind.FILM), now))
        assertSame(set, set.setClipEffects("c1", listOf(EffectChoice(EffectKind.BLUR), EffectChoice(EffectKind.BLUR)), now))
        assertEquals(emptyList(), set.setClipEffects("c1", emptyList(), now).clip("c1").effects)
    }

    @Test
    fun effects_refusedOnSounds() {
        val withSound = base.addAudio(audio("a1", 5_000_000), 0, "s1", trackIds::newId, now)

        assertSame(withSound, withSound.setClipEffects("s1", listOf(EffectChoice(EffectKind.BLUR)), now))
    }

    @Test
    fun chromaKeyAndMask_onlyOnOverlays() {
        val key = ChromaKey(strength = 0.7f)
        val mask = LayerMask(MaskShape.CIRCLE, width = 0.3f)
        assertSame(base, base.setClipChromaKey("c1", key, now))
        assertSame(base, base.setClipMask("c1", mask, now))

        val withOverlay = base.addOverlay(image("i1"), 2_000_000, "o1", trackIds::newId, now)
        val keyed = withOverlay.setClipChromaKey("o1", key, now).setClipMask("o1", mask, now)
        assertEquals(key, keyed.clip("o1").chromaKey)
        assertEquals(mask, keyed.clip("o1").mask)

        val cleared = keyed.setClipChromaKey("o1", null, now).setClipMask("o1", null, now)
        assertNull(cleared.clip("o1").chromaKey)
        assertNull(cleared.clip("o1").mask)
        assertSame(withOverlay, withOverlay.setClipChromaKey("o1", ChromaKey(strength = 2f), now), "an invalid key is refused")
        assertSame(withOverlay, withOverlay.setClipMask("o1", LayerMask(MaskShape.CIRCLE, width = 0f), now), "an invalid mask is refused")
    }
}
