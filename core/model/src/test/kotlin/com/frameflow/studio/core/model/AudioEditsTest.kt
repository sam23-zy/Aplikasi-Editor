package com.frameflow.studio.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class AudioEditsTest {
    private val now = 9_000L
    private val trackIds = SequentialIds("track")

    /** A 30 s video with sound on the main track, as clip c1. */
    private val base: ProjectDocument =
        emptyDocument().appendAssets(listOf(video("v1", 30_000_000, hasAudio = true)), 3_000_000, SequentialIds("c")::newId, 1_000)

    private val song = audio("s1", 240_000_000)

    @Test
    fun addAudio_fitsTheRestOfTheProject() {
        val doc = base.addAudio(song, atUs = 10_000_000, newId = "m1", newTrackId = trackIds::newId, nowMillis = now)

        val clip = doc.timeline.tracks.single { it.kind == TrackKind.AUDIO }.clips.single()
        assertEquals(Clip("m1", "s1", startUs = 10_000_000, sourceStartUs = 0, sourceEndUs = 20_000_000), clip)
        assertEquals(listOf("v1", "s1"), doc.assets.map { it.id })
        assertEquals(now, doc.updatedAtMillis)
    }

    @Test
    fun addAudio_atTheEndKeepsItsOwnLength() {
        val short = audio("s2", 5_000_000)

        assertEquals(5_000_000L, base.addAudio(short, 30_000_000, "m1", trackIds::newId, now).timeline.clips.single { it.id == "m1" }.durationUs)
        assertEquals(5_000_000L, base.addAudio(short, 29_950_000, "m1", trackIds::newId, now).timeline.clips.single { it.id == "m1" }.durationUs)
        assertEquals(240_000_000L, base.addAudio(song, 1_000_000, "m1", trackIds::newId, now, fitToProject = false).timeline.clips.single { it.id == "m1" }.durationUs)
        assertEquals(3_000_000L, base.addAudio(short, 27_000_000, "m1", trackIds::newId, now).timeline.clips.single { it.id == "m1" }.durationUs)
    }

    @Test
    fun addAudio_reusesTheAssetWithTheSameUri() {
        val once = base.addAudio(song, 0, "m1", trackIds::newId, now)

        val twice = once.addAudio(song.copy(id = "s9"), 0, "m2", trackIds::newId, now)

        assertEquals(listOf("v1", "s1"), twice.assets.map { it.id })
        assertEquals("s1", twice.timeline.clips.single { it.id == "m2" }.assetId)
        assertEquals(2, twice.timeline.tracks.count { it.kind == TrackKind.AUDIO })
    }

    @Test
    fun addAudio_refusesWhenSixLanesAreFull() {
        var doc = base
        repeat(6) { doc = doc.addAudio(song, 0, "m$it", trackIds::newId, now) }
        assertEquals(6, doc.timeline.tracks.count { it.kind == TrackKind.AUDIO })

        assertSame(doc, doc.addAudio(song, 0, "m7", trackIds::newId, now))
        assertSame(base, base.addAudio(video("v2", 5_000_000, hasAudio = true), 0, "m1", trackIds::newId, now), "only sound files are added as audio")
    }

    @Test
    fun setClipFades_areFittedToTheClip() {
        val doc = base.addAudio(audio("s2", 4_000_000), 0, "m1", trackIds::newId, now)

        val clip = doc.setClipFades("m1", 3_000_000, 3_000_000, now).timeline.clips.single { it.id == "m1" }
        assertEquals(2_000_000L to 2_000_000L, clip.fadeInUs to clip.fadeOutUs)
        val video = doc.setClipFades("c1", 1_000_000, 500_000, now).timeline.mainTrack!!.clips.single()
        assertEquals(1_000_000L to 500_000L, video.fadeInUs to video.fadeOutUs)
        val silent = emptyDocument().appendAssets(listOf(video("v1", 5_000_000)), 3_000_000, SequentialIds("c")::newId, 1_000)
        assertSame(silent, silent.setClipFades("c1", 1_000_000, 0, now), "a video without sound has nothing to fade")
    }

    @Test
    fun extractAudio_addsTheSoundAndSilencesTheVideo() {
        val doc = base.setClipSpeed("c1", 2f, now).setClipVolume("c1", 0.8f, now).trimClip("c1", TrimEdge.START, 1_000_000, now)
        val video = doc.timeline.mainTrack!!.clips.single()

        val extracted = doc.extractAudio("c1", "m1", trackIds::newId, now)

        val sound = extracted.timeline.tracks.single { it.kind == TrackKind.AUDIO }.clips.single()
        assertEquals(
            Clip("m1", "v1", video.startUs, video.sourceStartUs, video.sourceEndUs, speed = 2f, volume = 0.8f),
            sound,
        )
        assertEquals(0f, extracted.timeline.mainTrack!!.clips.single().volume)
        assertSame(extracted, extracted.extractAudio("c1", "m2", trackIds::newId, now), "nothing left to extract")
    }

    @Test
    fun extractAudio_ofAnOverlayVideoMovesItsSoundToASoundLane() {
        val doc = base.addOverlay(video("v2", 4_000_000, hasAudio = true), atUs = 2_000_000, newId = "o1", newTrackId = trackIds::newId, nowMillis = now)
        val overlay = doc.timeline.clips.single { it.id == "o1" }

        val extracted = doc.extractAudio("o1", "m1", trackIds::newId, now)

        val sound = extracted.timeline.tracks.single { it.kind == TrackKind.AUDIO }.clips.single()
        assertEquals(Clip("m1", "v2", overlay.startUs, overlay.sourceStartUs, overlay.sourceEndUs), sound)
        assertEquals(0f, extracted.timeline.clips.single { it.id == "o1" }.volume, "the overlay is silenced")
    }

    @Test
    fun extractAudio_refusesAVideoWithoutSound() {
        val silent = emptyDocument().appendAssets(listOf(video("v1", 5_000_000)), 3_000_000, SequentialIds("c")::newId, 1_000)

        assertSame(silent, silent.extractAudio("c1", "m1", trackIds::newId, now))
        assertSame(base, base.extractAudio("nothing", "m1", trackIds::newId, now))
    }

    @Test
    fun slowingALaneClipStopsBeforeTheNextItem() {
        val doc = base.addAudio(audio("s2", 4_000_000), 0, "m1", trackIds::newId, now)
            .addAudio(audio("s3", 4_000_000), 6_000_000, "m2", trackIds::newId, now)

        val slowed = doc.setClipSpeed("m1", 0.25f, now).timeline.clips.single { it.id == "m1" }

        assertEquals(6_000_000L, slowed.endUs, "four seconds of sound stretched to the next clip at 6 s")
        assertEquals(2f, doc.setClipSpeed("m1", 2f, now).timeline.clips.single { it.id == "m1" }.speed)
        assertEquals(0.25f, doc.setClipSpeed("m2", 0.25f, now).timeline.clips.single { it.id == "m2" }.speed, "nothing after the last clip")
        assertEquals(0.5f, doc.setClipVolume("m2", 0.5f, now).timeline.clips.single { it.id == "m2" }.volume)
    }
}
