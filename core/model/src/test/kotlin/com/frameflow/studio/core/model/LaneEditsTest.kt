package com.frameflow.studio.core.model

import com.frameflow.studio.core.model.TrimEdge.END
import com.frameflow.studio.core.model.TrimEdge.START
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class LaneEditsTest {
    private val now = 9_000L
    private val song = audio("s1", 60_000_000)

    /** A 30 s video on the main track (clip c1) and a 60 s song in the project. */
    private val base: ProjectDocument =
        emptyDocument().appendAssets(listOf(video("v1", 30_000_000, hasAudio = true)), 3_000_000, SequentialIds("c")::newId, 1_000)
            .let { it.copy(assets = it.assets + song) }

    private val trackIds = SequentialIds("track")

    private fun music(id: String, startUs: Long, lengthUs: Long) = Clip(id, "s1", startUs, 0, lengthUs)

    private fun title(id: String, startUs: Long, lengthUs: Long = 2_000_000) = TextClip(id, startUs, lengthUs, id)

    private fun ProjectDocument.with(vararg tracks: Track) = copy(timeline = Timeline(timeline.tracks + tracks))

    @Test
    fun screenOrderPutsCaptionsFirstAndTopLayersFirst() {
        val doc = base.with(
            Track("x1", TrackKind.TEXT, texts = listOf(title("t1", 0))),
            Track("x2", TrackKind.TEXT, texts = listOf(title("t2", 0))),
            Track("cc", TrackKind.CAPTIONS, texts = listOf(title("q1", 0)), captionStyle = CaptionStyle()),
            Track("a1", TrackKind.AUDIO, listOf(music("m1", 0, 1_000_000))),
            Track("a2", TrackKind.AUDIO, listOf(music("m2", 0, 1_000_000))),
        )

        assertEquals(listOf("cc", "x2", "x1", "main", "a1", "a2"), doc.timeline.lanesInScreenOrder().map { it.id })
    }

    @Test
    fun newTextTrackBecomesTheTopLayer() {
        val timeline = base.with(
            Track("x1", TrackKind.TEXT, texts = listOf(title("t1", 0))),
            Track("cc", TrackKind.CAPTIONS, texts = listOf(title("q1", 0)), captionStyle = CaptionStyle()),
            Track("a1", TrackKind.AUDIO, listOf(music("m1", 0, 1_000_000))),
        ).timeline

        val added = timeline.withNewTrack(Track("x2", TrackKind.TEXT)).withNewTrack(Track("a2", TrackKind.AUDIO))

        assertEquals(listOf("main", "x1", "x2", "cc", "a1", "a2"), added.tracks.map { it.id })
        assertEquals("x2", added.lanesInScreenOrder()[1].id, "the new text lane is drawn above the old one")
    }

    @Test
    fun fitsChecksOverlapsAsHalfOpenRanges() {
        val lane = Track("a1", TrackKind.AUDIO, listOf(music("m1", 1_000_000, 2_000_000)))

        assertTrue(lane.fits(0, 1_000_000), "ends where the item starts")
        assertTrue(lane.fits(3_000_000, 1_000_000), "starts where the item ends")
        assertFalse(lane.fits(2_000_000, 2_000_000))
        assertTrue(lane.fits(2_000_000, 2_000_000, ignoringId = "m1"))
        assertFalse(lane.fits(-1, 100_000))
    }

    @Test
    fun placeText_usesTheFirstLaneWithRoomThenANewOne() {
        val doc = base.placeText(TrackKind.TEXT, title("t1", 0), trackIds::newId, now)
            .placeText(TrackKind.TEXT, title("t2", 5_000_000), trackIds::newId, now)
            .placeText(TrackKind.TEXT, title("t3", 1_000_000), trackIds::newId, now)

        val lanes = doc.timeline.tracks.filter { it.kind == TrackKind.TEXT }
        assertEquals(listOf(listOf("t1", "t2"), listOf("t3")), lanes.map { lane -> lane.texts.map { it.id } })
        assertEquals(listOf("track1", "track2"), lanes.map { it.id })
        assertEquals(now, doc.updatedAtMillis)
    }

    @Test
    fun placeText_refusesASeventhTextLane() {
        var doc = base
        repeat(6) { doc = doc.placeText(TrackKind.TEXT, title("t$it", 0), trackIds::newId, now) }
        assertEquals(6, doc.timeline.tracks.count { it.kind == TrackKind.TEXT })

        assertSame(doc, doc.placeText(TrackKind.TEXT, title("t7", 0), trackIds::newId, now))
    }

    @Test
    fun placeText_newCaptionTrackHasTheDefaultStyle() {
        val doc = base.placeText(TrackKind.CAPTIONS, title("q1", 0), trackIds::newId, now)

        assertEquals(CaptionStyle(), doc.timeline.captionTrack?.captionStyle)
        assertSame(doc, doc.placeText(TrackKind.CAPTIONS, title("q2", 500_000), trackIds::newId, now), "one caption track, and it is taken there")
    }

    @Test
    fun placeClip_refusesAKindThatHoldsNoClipsAndAnIdInUse() {
        assertSame(base, base.placeClip(TrackKind.TEXT, music("m1", 0, 1_000_000), trackIds::newId, now))
        assertSame(base, base.placeClip(TrackKind.MAIN, music("m1", 0, 1_000_000), trackIds::newId, now))
        assertSame(base, base.placeClip(TrackKind.AUDIO, music("c1", 0, 1_000_000), trackIds::newId, now))
        assertSame(base, base.placeText(TrackKind.AUDIO, title("t1", 0), trackIds::newId, now))
    }

    @Test
    fun moveItem_toAnOccupiedSpotGoesToAnotherLane() {
        val doc = base.with(
            Track("a1", TrackKind.AUDIO, listOf(music("m1", 0, 5_000_000), music("m2", 6_000_000, 2_000_000))),
        )

        val moved = doc.moveItem("m2", 1_000_000, "a1", trackIds::newId, now)

        assertEquals(listOf("m1"), moved.timeline.tracks.first { it.id == "a1" }.clips.map { it.id })
        val other = moved.timeline.tracks.last()
        assertEquals("track1" to listOf("m2"), other.id to other.clips.map { it.id })
        assertEquals(1_000_000L, other.clips.single().startUs)
    }

    @Test
    fun moveItem_inTimeOnItsOwnLane() {
        val doc = base.with(Track("a1", TrackKind.AUDIO, listOf(music("m1", 0, 5_000_000), music("m2", 6_000_000, 2_000_000))))

        val moved = doc.moveItem("m1", -3_000_000, null, trackIds::newId, now).timeline.tracks.single { it.id == "a1" }
        assertEquals(listOf(0L, 6_000_000L), moved.clips.map { it.startUs }, "clamped at zero")
        val later = doc.moveItem("m1", 9_000_000, null, trackIds::newId, now).timeline.tracks.single { it.id == "a1" }
        assertEquals(listOf("m2", "m1"), later.clips.map { it.id }, "kept in order")
        assertSame(doc, doc.moveItem("m1", 0, "a1", trackIds::newId, now))
        assertSame(doc, doc.moveItem("c1", 1_000_000, null, trackIds::newId, now), "the main track is not moved here")
    }

    @Test
    fun moveItem_neverCrossesKinds() {
        val doc = base.with(
            Track("x1", TrackKind.TEXT, texts = listOf(title("t1", 0))),
            Track("a1", TrackKind.AUDIO, listOf(music("m1", 0, 5_000_000))),
        )

        val moved = doc.moveItem("m1", 2_000_000, "x1", trackIds::newId, now)

        assertEquals(TrackKind.AUDIO, moved.timeline.trackOf("m1")?.kind)
        assertEquals(2_000_000L, moved.timeline.clips.single { it.id == "m1" }.startUs)
        assertEquals(listOf("t1"), moved.timeline.tracks.single { it.id == "x1" }.texts.map { it.id })
    }

    @Test
    fun trimItem_stopsAtTheNeighbour() {
        val doc = base.with(Track("x1", TrackKind.TEXT, texts = listOf(title("t1", 0), title("t2", 3_000_000))))

        val longer = doc.trimItem("t1", END, 5_000_000, now).timeline.texts.single { it.id == "t1" }
        assertEquals(3_000_000L, longer.endUs)
        val earlier = doc.trimItem("t2", START, -5_000_000, now).timeline.texts.single { it.id == "t2" }
        assertEquals(2_000_000L to 5_000_000L, earlier.startUs to earlier.endUs)
        val shortest = doc.trimItem("t2", START, 9_000_000, now).timeline.texts.single { it.id == "t2" }
        assertEquals(MIN_CLIP_US, shortest.durationUs)
        assertEquals(5_000_000L, shortest.endUs)
    }

    @Test
    fun trimItem_ofALaneClipKeepsItsOtherEdge() {
        val doc = base.with(Track("a1", TrackKind.AUDIO, listOf(Clip("m1", "s1", 10_000_000, 20_000_000, 30_000_000))))

        val clip = doc.trimItem("m1", START, -4_000_000, now).timeline.clips.single { it.id == "m1" }

        assertEquals(6_000_000L to 16_000_000L, clip.startUs to clip.sourceStartUs)
        assertEquals(20_000_000L, clip.endUs)
    }

    @Test
    fun trimRange_ofAnAudioClipIsLimitedByItsSource() {
        val clip = Clip("m1", "s1", 30_000_000, 10_000_000, 20_000_000, speed = 2f)
        val doc = base.with(Track("a1", TrackKind.AUDIO, listOf(clip)))

        assertEquals(TrimRange(earliestStartUs = 25_000_000, latestEndUs = 55_000_000), doc.trimRange("m1"))
        val withNeighbours = base.with(Track("a1", TrackKind.AUDIO, listOf(music("m0", 27_000_000, 1_000_000), clip, music("m2", 40_000_000, 1_000_000))))
        assertEquals(TrimRange(28_000_000, 40_000_000), withNeighbours.trimRange("m1"))
        assertNull(doc.trimRange("nothing"))
    }

    @Test
    fun trimRanges_giveEveryItemOfALaneItsTrimRange() {
        val clip = Clip("m1", "s1", 30_000_000, 10_000_000, 20_000_000, speed = 2f)
        val sound = Track("a1", TrackKind.AUDIO, listOf(music("m0", 27_000_000, 1_000_000), clip, music("m2", 40_000_000, 1_000_000)))
        val titles = Track("x1", TrackKind.TEXT, texts = listOf(title("t1", 1_000_000), title("t2", 5_000_000)))
        val doc = base.with(sound, titles)

        for (track in doc.timeline.tracks) {
            val each = (track.clips.map { it.id } + track.texts.map { it.id }).associateWith { doc.trimRange(it) }
            assertEquals(each, doc.trimRanges(track), track.id)
        }
    }

    @Test
    fun trimRange_ofATextIsLimitedByTheLongestItem() {
        val doc = base.with(Track("x1", TrackKind.TEXT, texts = listOf(title("t1", 1_000_000))))

        assertEquals(TrimRange(0, 1_000_000 + MAX_ITEM_US), doc.trimRange("t1"))
    }

    @Test
    fun splitItem_textGivesTwoHalvesWithTheAnimationSplit() {
        val animated = title("t1", 1_000_000, 4_000_000).copy(animation = TextAnimation(enter = TextEnter.POP, exit = TextExit.FADE, loop = TextLoop.PULSE))
        val doc = base.with(Track("x1", TrackKind.TEXT, texts = listOf(animated)))

        assertFalse(doc.canSplitItem("t1", 1_050_000))
        assertTrue(doc.canSplitItem("t1", 3_000_000))
        val (first, second) = doc.splitItem("t1", 3_000_000, "t9", now).timeline.texts

        assertEquals(TextAnimation(enter = TextEnter.POP, exit = TextExit.NONE, loop = TextLoop.PULSE), first.animation)
        assertEquals(TextAnimation(enter = TextEnter.NONE, exit = TextExit.FADE, loop = TextLoop.PULSE), second.animation)
        assertEquals(listOf(1_000_000L to 3_000_000L, 3_000_000L to 5_000_000L), listOf(first, second).map { it.startUs to it.endUs })
        assertEquals("t9" to animated.text, second.id to second.text)
    }

    @Test
    fun splitItem_ofALaneClipCutsItsSource() {
        val doc = base.with(Track("a1", TrackKind.AUDIO, listOf(Clip("m1", "s1", 2_000_000, 0, 10_000_000, fadeInUs = 1_000_000, fadeOutUs = 1_000_000))))

        val (first, second) = doc.splitItem("m1", 6_000_000, "m9", now).timeline.clips.filter { it.assetId == "s1" }

        assertEquals(2_000_000L to 6_000_000L, first.startUs to first.endUs)
        assertEquals(6_000_000L to 12_000_000L, second.startUs to second.endUs)
        assertEquals(4_000_000L, second.sourceStartUs)
        assertEquals(1_000_000L to 0L, first.fadeInUs to first.fadeOutUs)
        assertEquals(0L to 1_000_000L, second.fadeInUs to second.fadeOutUs)
    }

    @Test
    fun duplicateItem_goesAfterTheOriginalOrOnAnotherLane() {
        val doc = base.with(Track("a1", TrackKind.AUDIO, listOf(music("m1", 0, 4_000_000), music("m2", 5_000_000, 1_000_000))))

        val afterIt = doc.duplicateItem("m2", "m3", trackIds::newId, now).timeline.tracks.single { it.id == "a1" }
        assertEquals(listOf(0L, 5_000_000L, 6_000_000L), afterIt.clips.map { it.startUs })

        val elsewhere = doc.duplicateItem("m1", "m3", trackIds::newId, now).timeline
        assertEquals(listOf("m1", "m2"), elsewhere.tracks.single { it.id == "a1" }.clips.map { it.id })
        assertEquals(0L, elsewhere.tracks.single { it.id == "track1" }.clips.single().startUs, "at the same start on a new lane")
    }

    @Test
    fun removeItem_dropsTheEmptyLaneAndTheSelection() {
        val doc = base.with(
            Track("x1", TrackKind.TEXT, texts = listOf(title("t1", 0))),
            Track("a1", TrackKind.AUDIO, listOf(music("m1", 0, 1_000_000))),
        ).let { it.copy(editorState = it.editorState.copy(selectedClipId = "t1")) }

        val removed = doc.removeItem("t1", now)

        assertEquals(listOf("main", "a1"), removed.timeline.tracks.map { it.id })
        assertNull(removed.editorState.selectedClipId)
        assertEquals(now, removed.updatedAtMillis)
        assertSame(doc, doc.removeItem("nothing", now))
        assertEquals(listOf("main", "x1"), doc.removeClip("m1", now).timeline.tracks.map { it.id }, "removeClip removes any item")
    }

    @Test
    fun setTrackOff_mutesAudioAndHidesText() {
        val doc = base.with(
            Track("x1", TrackKind.TEXT, texts = listOf(title("t1", 0))),
            Track("a1", TrackKind.AUDIO, listOf(music("m1", 0, 1_000_000))),
        )

        val off = doc.setTrackOff("a1", true, now).setTrackOff("x1", true, now).setTrackOff("main", true, now)

        assertEquals(listOf(true, false, true), listOf("main", "x1", "a1").map { id -> off.timeline.tracks.single { it.id == id }.muted })
        assertEquals(listOf(false, true, false), listOf("main", "x1", "a1").map { id -> off.timeline.tracks.single { it.id == id }.hidden })
        assertSame(off, off.setTrackOff("a1", true, now))
        assertSame(doc, doc.setTrackOff("nothing", true, now))
    }

    @Test
    fun removingAMainClipMovesNothingOnOtherTracks() {
        val doc = emptyDocument().appendAssets(listOf(video("v1", 4_000_000), video("v2", 4_000_000)), 3_000_000, SequentialIds("c")::newId, 1_000)
            .let { it.copy(assets = it.assets + song) }
            .with(
                Track("x1", TrackKind.TEXT, texts = listOf(title("t1", 5_000_000))),
                Track("a1", TrackKind.AUDIO, listOf(music("m1", 6_000_000, 1_000_000))),
            )

        val removed = doc.removeClip("c1", now)

        assertEquals(5_000_000L, removed.timeline.texts.single().startUs)
        assertEquals(6_000_000L, removed.timeline.clips.single { it.id == "m1" }.startUs)
        assertEquals(4_000_000L, removed.durationUs, "both are now past the end, and kept")
    }
}
