package com.frameflow.studio.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class FreezeReverseEditsTest {
    private val now = 9_000L
    private val still = image("f1").copy(uri = "ff-project:freeze-f1.png")

    /** One 4 s main video "c1". */
    private val base = emptyDocument().appendAssets(listOf(video("v1", 4_000_000)), 3_000_000, SequentialIds("c")::newId, 1_000)

    private fun ProjectDocument.clip(id: String) = timeline.clips.single { it.id == id }

    private fun ProjectDocument.mainClips() = timeline.mainTrack!!.clips

    private fun ProjectDocument.withClip(id: String, change: (Clip) -> Clip) = copy(
        timeline = Timeline(timeline.tracks.map { track -> track.copy(clips = track.clips.map { if (it.id == id) change(it) else it }).let { if (it.kind == TrackKind.MAIN) it.packed() else it } }),
    )

    @Test
    fun freeze_splitsAndInsertsAThreeSecondStill() {
        val look = base.withClip("c1") {
            it.copy(
                transform = ClipTransform(rotationDegrees = 90),
                grade = ColorGrade(adjustments = Adjustments(exposure = 0.5f)),
                effects = listOf(EffectChoice(EffectKind.VHS)),
                fadeInUs = 500_000,
            )
        }

        val frozen = look.freezeFrame("c1", 1_000_000, still, "s1", "c2", now)

        val clips = frozen.mainClips()
        assertEquals(listOf("c1", "s1", "c2"), clips.map { it.id })
        assertEquals(listOf(0L to 1_000_000L, 1_000_000L to 4_000_000L, 4_000_000L to 7_000_000L), clips.map { it.startUs to it.endUs })
        assertEquals(1_000_000L, clips[2].sourceStartUs)
        val frame = clips[1]
        assertEquals("f1", frame.assetId)
        assertEquals(MediaKind.IMAGE, frozen.asset("f1")!!.kind)
        assertEquals(ClipTransform(rotationDegrees = 90), frame.transform)
        assertEquals(look.clip("c1").grade, frame.grade)
        assertEquals(listOf(EffectChoice(EffectKind.VHS)), frame.effects)
        assertTrue(frame.keyframes.isEmpty())
        assertNull(frame.transitionIn)
        assertEquals(0L, frame.fadeInUs)
        assertEquals(7_000_000L, frozen.durationUs)
        assertEquals(now, frozen.updatedAtMillis)
    }

    @Test
    fun freeze_nearTheStartGoesBefore() {
        val frozen = base.freezeFrame("c1", 50_000, still, "s1", "c2", now)

        assertEquals(listOf("s1", "c1"), frozen.mainClips().map { it.id })
        assertEquals(0L to 4_000_000L, frozen.clip("c1").let { it.sourceStartUs to it.sourceEndUs }, "not split")
    }

    @Test
    fun freeze_nearTheEndGoesAfter() {
        val frozen = base.freezeFrame("c1", 3_950_000, still, "s1", "c2", now)

        assertEquals(listOf("c1", "s1"), frozen.mainClips().map { it.id })
    }

    @Test
    fun freeze_isRefusedInsideATransition() {
        val two = emptyDocument().appendAssets(listOf(video("v1", 4_000_000), video("v2", 4_000_000)), 3_000_000, SequentialIds("c")::newId, 1_000)
            .withClip("c2") { it.copy(transitionIn = Transition(TransitionKind.DISSOLVE, 500_000)) }
        assertEquals(3_500_000L, two.clip("c2").startUs)

        assertFalse(two.canFreeze("c2", 3_700_000))
        assertSame(two, two.freezeFrame("c2", 3_700_000, still, "s1", "c3", now))
        assertTrue(two.canFreeze("c2", 4_200_000))
        assertFalse(two.canFreeze("c1", 3_700_000), "the overlap is outside c1's own part too")
    }

    @Test
    fun freeze_beforeAClipTakesItsTransition() {
        val dissolve = Transition(TransitionKind.DISSOLVE, 500_000)
        val two = emptyDocument().appendAssets(listOf(video("v1", 4_000_000), video("v2", 4_000_000)), 3_000_000, SequentialIds("c")::newId, 1_000)
            .withClip("c2") { it.copy(transitionIn = dissolve) }

        val frozen = two.freezeFrame("c2", 4_050_000, still, "s1", "c3", now)

        assertEquals(listOf("c1", "s1", "c2"), frozen.mainClips().map { it.id })
        assertEquals(dissolve, frozen.clip("s1").transitionIn)
        assertNull(frozen.clip("c2").transitionIn)
    }

    @Test
    fun freeze_takesThePlacementAtThatMoment() {
        val zoom = base.withClip("c1") {
            it.copy(keyframes = listOf(Keyframe(0, LayerPlacement(scale = 1f), Easing.LINEAR), Keyframe(4_000_000, LayerPlacement(scale = 2f))))
        }

        val frozen = zoom.freezeFrame("c1", 1_000_000, still, "s1", "c2", now)

        assertEquals(LayerPlacement(scale = 1.25f), frozen.clip("s1").placement)
    }

    @Test
    fun freeze_refusesPhotosOverlaysAndUsedIds() {
        val photo = emptyDocument().appendAssets(listOf(image("i1")), 3_000_000, SequentialIds("c")::newId, 1_000)
        assertFalse(photo.canFreeze("c1", 1_000_000))
        assertSame(base, base.freezeFrame("c1", 1_000_000, still, "c1", "c2", now), "the still's clip id is in use")
        assertSame(base, base.freezeFrame("c1", 1_000_000, still.copy(id = "v1"), "s1", "c2", now), "the still's asset id is in use")
    }

    @Test
    fun freezeSourceUs_followsSpeed() {
        val fast = base.withClip("c1") { it.copy(speed = 2f) }

        assertEquals(1_000_000L, fast.freezeSourceUs("c1", 500_000))
        assertNull(fast.freezeSourceUs("gone", 500_000))
    }

    /** A 20 s video "v1" whose main clip shows source 1–5 s. */
    private val trimmed = emptyDocument().appendAssets(listOf(video("v1", 20_000_000)), 3_000_000, SequentialIds("c")::newId, 1_000)
        .withClip("c1") { it.copy(sourceStartUs = 1_000_000, sourceEndUs = 5_000_000) }
    private val reversedCopy = video("r1", 4_000_000).copy(uri = "ff-project:reverse-v1-1000000-5000000.mp4")

    @Test
    fun reverse_usesTheCopyWithTheSameLengthAndSpeed() {
        val fast = trimmed.withClip("c1") { it.copy(speed = 2f, volume = 0.5f, effects = listOf(EffectChoice(EffectKind.FILM))) }

        val reversed = fast.reverseClip("c1", reversedCopy, now)

        val clip = reversed.clip("c1")
        assertEquals("r1", clip.assetId)
        assertEquals(0L to 4_000_000L, clip.sourceStartUs to clip.sourceEndUs)
        assertEquals(2f, clip.speed)
        assertEquals(fast.clip("c1").durationUs, clip.durationUs)
        assertEquals(ReverseSource("v1", 1_000_000, 5_000_000), clip.reversedFrom)
        assertEquals(0.5f, clip.volume)
        assertEquals(listOf(EffectChoice(EffectKind.FILM)), clip.effects)
        assertEquals(listOf("v1", "r1"), reversed.assets.map { it.id })
    }

    @Test
    fun reverse_mapsKeyframesOntoTheCopy() {
        val keyed = trimmed.withClip("c1") {
            it.copy(keyframes = listOf(Keyframe(2_000_000, LayerPlacement(centerX = 0f), Easing.LINEAR), Keyframe(4_000_000, LayerPlacement(centerX = 1f))))
        }

        val reversed = keyed.reverseClip("c1", reversedCopy, now)

        assertEquals(
            listOf(Keyframe(1_000_000, LayerPlacement(centerX = 1f), Easing.LINEAR), Keyframe(3_000_000, LayerPlacement(centerX = 0f))),
            reversed.clip("c1").keyframes,
            "in order, each move keeping its easing",
        )
    }

    @Test
    fun reverse_keepsTheMotionOfKeyframesPastTheEnd() {
        val keyed = trimmed.withClip("c1") {
            it.copy(keyframes = listOf(Keyframe(3_000_000, LayerPlacement(centerX = 0f), Easing.LINEAR), Keyframe(7_000_000, LayerPlacement(centerX = 1f))))
        }

        val reversed = keyed.reverseClip("c1", reversedCopy, now)

        assertEquals(
            listOf(Keyframe(0, LayerPlacement(centerX = 0.5f), Easing.LINEAR), Keyframe(2_000_000, LayerPlacement(centerX = 0f), Easing.LINEAR)),
            reversed.clip("c1").keyframes,
        )
    }

    @Test
    fun reverse_againRestoresTheOriginal() {
        val keyed = trimmed.withClip("c1") {
            it.copy(keyframes = listOf(Keyframe(2_000_000, LayerPlacement(centerX = 0f), Easing.LINEAR), Keyframe(4_000_000, LayerPlacement(centerX = 1f))))
        }

        val restored = keyed.reverseClip("c1", reversedCopy, now).restoreReversed("c1", now)

        assertEquals(keyed.clip("c1"), restored.clip("c1"))
        assertEquals(listOf("v1", "r1"), restored.assets.map { it.id }, "the copy stays in the project's media")
    }

    @Test
    fun restore_mapsTheTrimBackToTheOriginal() {
        val reversed = trimmed.reverseClip("c1", reversedCopy, now).withClip("c1") { it.copy(sourceStartUs = 500_000, sourceEndUs = 3_000_000) }

        val restored = reversed.restoreReversed("c1", now)

        assertEquals(2_000_000L to 4_500_000L, restored.clip("c1").let { it.sourceStartUs to it.sourceEndUs })
        assertNull(restored.clip("c1").reversedFrom)
        assertSame(trimmed, trimmed.restoreReversed("c1", now), "a clip that is not reversed stays")
    }

    @Test
    fun reverse_isLimitedToSixtySecondsOfSource() {
        val long = emptyDocument().appendAssets(listOf(video("v1", 70_000_000)), 3_000_000, SequentialIds("c")::newId, 1_000)
            .withClip("c1") { it.copy(sourceEndUs = 61_000_000) }
        assertFalse(long.canReverse("c1"))
        assertSame(long, long.reverseClip("c1", reversedCopy, now))
        assertTrue(long.withClip("c1") { it.copy(sourceEndUs = 60_000_000) }.canReverse("c1"))
        assertTrue(long.withClip("c1") { it.copy(reversedFrom = ReverseSource("v1", 0, 61_000_000)) }.canReverse("c1"), "a reversed clip can always go back")
    }

    @Test
    fun reverse_refusesPhotosAndSounds() {
        val trackIds = SequentialIds("track")
        val mixed = emptyDocument().appendAssets(listOf(image("i1")), 3_000_000, SequentialIds("c")::newId, 1_000)
            .addAudio(audio("a1", 5_000_000), 0, "s1", trackIds::newId, now)

        assertFalse(mixed.canReverse("c1"))
        assertFalse(mixed.canReverse("s1"))
        assertSame(mixed, mixed.reverseClip("s1", reversedCopy, now))
    }

    @Test
    fun reverse_ofAnOverlayVideo() {
        val trackIds = SequentialIds("track")
        val withOverlay = trimmed.addOverlay(video("v2", 2_000_000), 0, "o1", trackIds::newId, now)

        assertTrue(withOverlay.canReverse("o1"))
        val reversed = withOverlay.reverseClip("o1", video("r2", 2_000_000).copy(uri = "ff-project:reverse-v2-0-2000000.mp4"), now)
        assertEquals("r2", reversed.clip("o1").assetId)
        assertEquals(DEFAULT_OVERLAY_PLACEMENT, reversed.clip("o1").placement)
    }

    @Test
    fun reverse_reusesAnAssetWithTheCopysUri() {
        val again = trimmed.reverseClip("c1", reversedCopy, now).restoreReversed("c1", now)

        val reversed = again.reverseClip("c1", reversedCopy.copy(id = "r9"), now)

        assertEquals("r1", reversed.clip("c1").assetId)
        assertEquals(listOf("v1", "r1"), reversed.assets.map { it.id })
    }
}
