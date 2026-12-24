package com.frameflow.studio.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ReplaceEditsTest {
    private val now = 9_000L

    private val grade = ColorGrade(adjustments = Adjustments(exposure = 0.2f))
    private val effects = listOf(EffectChoice(EffectKind.FILM, 0.6f))
    private val dissolve = Transition(TransitionKind.DISSOLVE, 400_000)
    private val crop = ClipTransform(crop = CropRect(0.1f, 0.1f, 0.9f, 0.9f))
    private val small = LayerPlacement(scale = 1f)
    private val large = LayerPlacement(scale = 1.5f)

    /** Clip "cb": source 2–6 s of a 10 s video at speed 2, so 2 s on the timeline, after a 3 s photo "ca". */
    private val clipB = Clip(
        id = "cb",
        assetId = "b",
        startUs = 0,
        sourceStartUs = 2_000_000,
        sourceEndUs = 6_000_000,
        speed = 2f,
        volume = 0.7f,
        transform = crop,
        grade = grade,
        transitionIn = dissolve,
        keyframes = listOf(Keyframe(2_000_000, small), Keyframe(6_000_000, large)),
        effects = effects,
    )

    private fun document(vararg clips: Clip, assets: List<MediaAsset> = listOf(image("a"), video("b", 10_000_000))): ProjectDocument {
        val main = Track(id = "main", kind = TrackKind.MAIN, clips = clips.toList()).packed()
        return emptyDocument().copy(assets = assets, timeline = Timeline(listOf(main)))
    }

    private val clipA = Clip(id = "ca", assetId = "a", startUs = 0, sourceStartUs = 0, sourceEndUs = 3_000_000)
    private val project = document(clipA, clipB)

    private fun ProjectDocument.clip(id: String) = timeline.clips.single { it.id == id }

    @Test
    fun replaceKeepsTheClipsPlaceLookAndMotion() {
        val before = project.clip("cb")

        val replaced = assertNotNull(project.replaceClipMedia("cb", video("n", 20_000_000), now))

        val clip = replaced.clip("cb")
        assertEquals("n", clip.assetId)
        assertEquals(before.startUs, clip.startUs)
        assertEquals(before.durationUs, clip.durationUs)
        assertEquals(2f, clip.speed)
        assertEquals(0.7f, clip.volume)
        assertEquals(0L, clip.sourceStartUs)
        assertEquals(4_000_000L, clip.sourceEndUs)
        assertEquals(dissolve, clip.transitionIn)
        assertEquals(grade, clip.grade)
        assertEquals(effects, clip.effects)
        assertEquals(listOf(0L, 4_000_000L), clip.keyframes.map { it.atUs })
        assertEquals(listOf(small, large), clip.keyframes.map { it.placement })
        assertEquals(ClipTransform(), clip.transform)
        assertEquals(now, replaced.updatedAtMillis)
    }

    @Test
    fun aShorterVideoIsSlowedToFill() {
        val doc = document(Clip(id = "c", assetId = "b", startUs = 0, sourceStartUs = 0, sourceEndUs = 2_000_000))

        val clip = assertNotNull(doc.replaceClipMedia("c", video("n", 1_000_000), now)).clip("c")

        assertEquals(0.5f, clip.speed)
        assertEquals(0L, clip.sourceStartUs)
        assertEquals(1_000_000L, clip.sourceEndUs)
        assertEquals(2_000_000L, clip.durationUs)
    }

    @Test
    fun aVideoTooShortEvenSlowedIsRefused() {
        val doc = document(Clip(id = "c", assetId = "b", startUs = 0, sourceStartUs = 0, sourceEndUs = 2_000_000))

        assertNull(doc.replaceClipMedia("c", video("n", 400_000), now))
        assertNotNull(doc.replaceClipMedia("c", video("n", 500_000), now), "0.25× just fills it")
    }

    @Test
    fun aPhotoMakesAPhotoClipOfTheSameLength() {
        val clip = assertNotNull(project.replaceClipMedia("cb", image("n"), now)).clip("cb")

        assertEquals("n", clip.assetId)
        assertEquals(1f, clip.speed)
        assertEquals(0L, clip.sourceStartUs)
        assertEquals(2_000_000L, clip.sourceEndUs)
        assertEquals(listOf(0L, 2_000_000L), clip.keyframes.map { it.atUs })
    }

    @Test
    fun aPhotoClipTakesAVideoFromItsStart() {
        val clip = assertNotNull(project.replaceClipMedia("ca", video("n", 8_000_000), now)).clip("ca")

        assertEquals(1f, clip.speed)
        assertEquals(0L, clip.sourceStartUs)
        assertEquals(3_000_000L, clip.sourceEndUs)
        assertEquals(3_000_000L, clip.durationUs)
    }

    @Test
    fun motionOutsideTheTrimIsCutAtItsEdges() {
        val keyed = clipB.copy(keyframes = listOf(Keyframe(0, small), Keyframe(8_000_000, large)))
        val clip = assertNotNull(document(clipA, keyed).replaceClipMedia("cb", video("n", 20_000_000), now)).clip("cb")

        assertEquals(listOf(0L, 4_000_000L), clip.keyframes.map { it.atUs })
        // The placement at each edge of the trim, on the smooth move from 1 to 1.5 over 8 s.
        assertEquals(1.078125f, clip.keyframes.first().placement.scale, 1e-4f)
        assertEquals(1.421875f, clip.keyframes.last().placement.scale, 1e-4f)
        assertEquals(true, clip.keyframes.areValidKeyframes)
    }

    @Test
    fun replaceForgetsAReversedSource() {
        val reversed = clipB.copy(assetId = "r", sourceStartUs = 0, sourceEndUs = 4_000_000, reversedFrom = ReverseSource("b", 2_000_000, 6_000_000))
        val doc = document(clipA, reversed, assets = listOf(image("a"), video("b", 10_000_000), video("r", 4_000_000)))

        val replaced = assertNotNull(doc.replaceClipMedia("cb", video("n", 20_000_000), now))

        assertNull(replaced.clip("cb").reversedFrom)
        assertEquals(listOf("a", "n"), replaced.assets.map { it.id }, "neither the copy nor its source is used any more")
    }

    @Test
    fun theOldAssetGoesWhenNothingElseUsesIt() {
        val replaced = assertNotNull(project.replaceClipMedia("cb", video("n", 20_000_000), now))

        assertEquals(listOf("a", "n"), replaced.assets.map { it.id })
    }

    @Test
    fun theOldAssetStaysWhenAnotherClipUsesIt() {
        val again = Clip(id = "cc", assetId = "b", startUs = 0, sourceStartUs = 6_000_000, sourceEndUs = 8_000_000)

        val replaced = assertNotNull(document(clipA, clipB, again).replaceClipMedia("cb", video("n", 20_000_000), now))

        assertEquals(listOf("a", "b", "n"), replaced.assets.map { it.id })
    }

    @Test
    fun theOldAssetStaysWhenAReversedClipNamesIt() {
        val reversed = Clip(id = "cr", assetId = "r", startUs = 0, sourceStartUs = 0, sourceEndUs = 1_000_000, reversedFrom = ReverseSource("b", 0, 1_000_000))
        val doc = document(clipA, clipB, reversed, assets = listOf(image("a"), video("b", 10_000_000), video("r", 1_000_000)))

        val replaced = assertNotNull(doc.replaceClipMedia("cb", video("n", 20_000_000), now))

        assertEquals(listOf("a", "b", "r", "n"), replaced.assets.map { it.id })
    }

    @Test
    fun aKnownAssetIsReused() {
        val sameFile = image("a").copy(id = "a-again")

        val replaced = assertNotNull(project.replaceClipMedia("cb", sameFile, now))

        assertEquals("a", replaced.clip("cb").assetId)
        assertEquals(listOf("a"), replaced.assets.map { it.id })
    }

    @Test
    fun anotherFileWithAnIdInUseIsRefused() {
        assertNull(project.replaceClipMedia("cb", video("a", 20_000_000), now))
    }

    @Test
    fun onlyMainClipsCanBeReplaced() {
        val overlay = Track(id = "o", kind = TrackKind.OVERLAY, clips = listOf(Clip(id = "ov", assetId = "a", startUs = 0, sourceStartUs = 0, sourceEndUs = 1_000_000)))
        val doc = project.copy(timeline = Timeline(project.timeline.tracks + overlay))

        assertNull(doc.replaceClipMedia("ov", image("n"), now))
        assertNull(doc.replaceClipMedia("cb", audio("s", 20_000_000), now))
        assertNull(doc.replaceClipMedia("missing", image("n"), now))
    }

    @Test
    fun theTrackStaysLaidOut() {
        val replaced = assertNotNull(project.replaceClipMedia("cb", video("n", 1_500_000), now))

        val main = replaced.timeline.mainTrack!!
        assertEquals(main.packed(), main)
        assertEquals(project.durationUs, replaced.durationUs)
    }
}
