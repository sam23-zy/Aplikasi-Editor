package com.frameflow.studio.core.model

import com.frameflow.studio.core.model.TrimEdge.END
import com.frameflow.studio.core.model.TrimEdge.START
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ClipEditsTest {
    private val now = 9_000L

    /** Clips get the ids c1, c2, … in order; photos last 3 s. */
    private fun project(vararg assets: MediaAsset): ProjectDocument =
        emptyDocument().appendAssets(assets.toList(), photoDurationUs = 3_000_000, newId = SequentialIds("c")::newId, nowMillis = 1_000)

    private fun ProjectDocument.main(): List<Clip> = timeline.mainTrack!!.clips

    @Test
    fun trimClip_movesTheEdgeAndRepacksTheMainTrack() {
        val trimmed = project(video("v1", 10_000_000), image("i1")).trimClip("c1", START, 2_000_000, now)

        val clips = trimmed.main()
        assertEquals(2_000_000L to 10_000_000L, clips[0].sourceStartUs to clips[0].sourceEndUs)
        assertEquals(listOf(0L, 8_000_000L), clips.map { it.startUs })
        assertEquals(now, trimmed.updatedAtMillis)
    }

    @Test
    fun trimClip_clampsToMediaAndMinimumLength() {
        val doc = project(video("v1", 10_000_000))

        assertEquals(10_000_000L, doc.trimClip("c1", END, 5_000_000, now).main()[0].sourceEndUs)
        assertEquals(0L, doc.trimClip("c1", START, -5_000_000, now).main()[0].sourceStartUs)
        assertEquals(MIN_CLIP_US, doc.trimClip("c1", START, 100_000_000, now).main()[0].durationUs)
        assertEquals(MIN_CLIP_US, doc.trimClip("c1", END, -100_000_000, now).main()[0].durationUs)
        assertSame(doc, doc.trimClip("c1", END, 5_000_000, now), "an edge already at the end of the media stays")
    }

    @Test
    fun trimClip_honoursSpeed() {
        val doc = project(video("v1", 10_000_000)).setClipSpeed("c1", 2f, now)

        val clip = doc.trimClip("c1", END, -1_000_000, now).main()[0]

        assertEquals(8_000_000L, clip.sourceEndUs)
        assertEquals(4_000_000L, clip.durationUs)
    }

    @Test
    fun trimClip_changesAPhotosDuration() {
        val doc = project(image("i1"))

        assertEquals(5_000_000L, doc.trimClip("c1", END, 2_000_000, now).main()[0].durationUs)
        val fromStart = doc.trimClip("c1", START, 1_000_000, now).main()[0]
        assertEquals(2_000_000L, fromStart.durationUs)
        assertEquals(0L, fromStart.sourceStartUs)
        assertEquals(MAX_PHOTO_US, doc.trimClip("c1", END, 3_600_000_000, now).main()[0].durationUs)
        assertEquals(MIN_CLIP_US, doc.trimClip("c1", START, 10_000_000, now).main()[0].durationUs)
    }

    @Test
    fun splitClip_makesTwoClipsThatPlayTheSameMedia() {
        val transform = ClipTransform(rotationDegrees = 90)
        val doc = project(video("v1", 10_000_000, hasAudio = true))
            .setClipVolume("c1", 0.5f, now)
            .setClipTransform("c1", transform, now)

        val split = doc.splitClip("c1", 4_000_000, "new", now)

        val clips = split.main()
        assertEquals(listOf("c1", "new"), clips.map { it.id })
        assertEquals(listOf(0L to 4_000_000L, 4_000_000L to 10_000_000L), clips.map { it.sourceStartUs to it.sourceEndUs })
        assertEquals(listOf(0L, 4_000_000L), clips.map { it.startUs })
        assertEquals(doc.durationUs, split.durationUs)
        assertTrue(clips.all { it.volume == 0.5f && it.transform == transform && it.assetId == "v1" })
    }

    @Test
    fun splitClip_honoursSpeedAndClipStart() {
        // A 3 s photo, then 8 s of video at 2x (4 s on the timeline, from 3 s).
        val doc = project(image("i1"), video("v1", 8_000_000)).setClipSpeed("c2", 2f, now)

        val clips = doc.splitClip("c2", 4_000_000, "new", now).main()

        assertEquals(2_000_000L, clips[1].sourceEndUs)
        assertEquals(2_000_000L, clips[2].sourceStartUs)
        assertEquals(listOf(1f, 2f, 2f), clips.map { it.speed })
        assertEquals(listOf(0L, 3_000_000L, 4_000_000L), clips.map { it.startUs })
    }

    @Test
    fun splitClip_refusesWithinATenthOfASecondOfAnEdge() {
        val doc = project(video("v1", 10_000_000))

        assertFalse(doc.canSplit("c1", 50_000))
        assertFalse(doc.canSplit("c1", 9_950_000))
        assertTrue(doc.canSplit("c1", 100_000))
        assertTrue(doc.canSplit("c1", 9_900_000))
        assertFalse(doc.canSplit("missing", 1_000_000))
        assertSame(doc, doc.splitClip("c1", 50_000, "new", now))
    }

    @Test
    fun splitClip_splitsAPhoto() {
        val clips = project(image("i1")).splitClip("c1", 1_000_000, "new", now).main()

        assertEquals(listOf(1_000_000L, 2_000_000L), clips.map { it.durationUs })
        assertEquals(listOf(0L, 0L), clips.map { it.sourceStartUs })
    }

    @Test
    fun duplicateClip_insertsACopyAfterTheOriginal() {
        val clips = project(video("v1", 5_000_000), image("i1")).duplicateClip("c1", "dup", now).main()

        assertEquals(listOf("c1", "dup", "c2"), clips.map { it.id })
        assertEquals(listOf(0L, 5_000_000L, 10_000_000L), clips.map { it.startUs })
        assertEquals(clips[0].copy(id = "dup", startUs = 5_000_000), clips[1])
    }

    @Test
    fun moveClip_reordersAndRepacks() {
        val doc = project(video("a", 1_000_000), video("b", 2_000_000), video("c", 3_000_000))

        val moved = doc.moveClip("c1", 2, now).main()

        assertEquals(listOf("c2", "c3", "c1"), moved.map { it.id })
        assertEquals(listOf(0L, 2_000_000L, 5_000_000L), moved.map { it.startUs })
        assertEquals(listOf("c3", "c1", "c2"), doc.moveClip("c3", -5, now).main().map { it.id })
        assertSame(doc, doc.moveClip("c1", 0, now))
    }

    @Test
    fun setClipSpeed_clampsAndIgnoresPhotos() {
        val doc = project(video("v1", 8_000_000), image("i1"))

        assertEquals(MAX_SPEED, doc.setClipSpeed("c1", 8f, now).main()[0].speed)
        assertEquals(MIN_SPEED, doc.setClipSpeed("c1", 0.1f, now).main()[0].speed)
        assertEquals(listOf(0L, 4_000_000L), doc.setClipSpeed("c1", 2f, now).main().map { it.startUs })
        assertSame(doc, doc.setClipSpeed("c2", 2f, now))
        assertSame(doc, doc.setClipSpeed("c1", Float.NaN, now))
    }

    @Test
    fun setClipVolume_clampsAndIgnoresClipsWithoutSound() {
        val doc = project(video("v1", 5_000_000, hasAudio = true), video("v2", 5_000_000), image("i1"))

        assertEquals(MAX_VOLUME, doc.setClipVolume("c1", 3f, now).main()[0].volume)
        assertEquals(0f, doc.setClipVolume("c1", -1f, now).main()[0].volume)
        assertSame(doc, doc.setClipVolume("c2", 0.5f, now))
        assertSame(doc, doc.setClipVolume("c3", 0.5f, now))
        assertSame(doc, doc.setClipVolume("c1", Float.NaN, now))
    }

    @Test
    fun setClipTransform_appliesToVisualClips() {
        val doc = project(video("v1", 5_000_000), image("i1"))
        val turned = ClipTransform(rotationDegrees = 90, flipHorizontal = true)

        assertEquals(turned, doc.setClipTransform("c1", turned, now).main()[0].transform)
        assertEquals(turned, doc.setClipTransform("c2", turned, now).main()[1].transform)
        assertSame(doc, doc.setClipTransform("c1", ClipTransform(rotationDegrees = 45), now))
        assertSame(doc, doc.setClipTransform("c1", ClipTransform(crop = CropRect(0f, 0f, 0.04f, 1f)), now))
    }

    @Test
    fun setClipGrade_appliesToVisualClipsOnly() {
        val doc = project(video("v1", 5_000_000), image("i1"))
        val grade = ColorGrade(adjustments = Adjustments(saturation = -1f), filter = FilterChoice.builtin("film"))

        assertEquals(grade, doc.setClipGrade("c1", grade, now).main()[0].grade)
        assertEquals(grade, doc.setClipGrade("c2", grade, now).main()[1].grade)
        assertEquals(now, doc.setClipGrade("c1", grade, now).updatedAtMillis)
        assertSame(doc, doc.setClipGrade("c1", ColorGrade(), now), "unchanged")
        assertSame(doc, doc.setClipGrade("c1", ColorGrade(adjustments = Adjustments(tint = 2f)), now), "invalid")

        val sound = MediaAsset(id = "a1", uri = "content://audio/1", kind = MediaKind.AUDIO, displayName = "a.m4a", durationUs = 5_000_000)
        val audioClip = Clip(id = "c9", assetId = "a1", startUs = 0, sourceStartUs = 0, sourceEndUs = 5_000_000)
        val withAudio = emptyDocument().copy(
            assets = listOf(sound),
            timeline = Timeline(listOf(Track(id = "t1", kind = TrackKind.MAIN, clips = listOf(audioClip)))),
        )
        assertSame(withAudio, withAudio.setClipGrade("c9", grade, now))
    }

    @Test
    fun setCanvasAspect_changesOnlyTheAspect() {
        val doc = project(video("v1", 5_000_000))

        val wide = doc.setCanvasAspect(AspectRatio.Landscape16x9, now)

        assertEquals(doc.canvas.copy(aspectRatio = AspectRatio.Landscape16x9), wide.canvas)
        assertEquals(doc.timeline, wide.timeline)
        assertEquals(now, wide.updatedAtMillis)
        assertSame(doc, doc.setCanvasAspect(doc.canvas.aspectRatio, now))
    }

    @Test
    fun editsOfAnUnknownClipChangeNothing() {
        val doc = project(video("v1", 5_000_000, hasAudio = true))

        val edits = listOf<(ProjectDocument) -> ProjectDocument>(
            { it.trimClip("missing", START, 1_000_000, now) },
            { it.splitClip("missing", 1_000_000, "n", now) },
            { it.duplicateClip("missing", "n", now) },
            { it.moveClip("missing", 0, now) },
            { it.setClipSpeed("missing", 2f, now) },
            { it.setClipVolume("missing", 0.5f, now) },
            { it.setClipTransform("missing", ClipTransform(rotationDegrees = 90), now) },
            { it.setClipGrade("missing", ColorGrade(adjustments = Adjustments(exposure = 0.1f)), now) },
        )
        edits.forEach { edit -> assertSame(doc, edit(doc)) }
    }
}
