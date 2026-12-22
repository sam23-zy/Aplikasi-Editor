package com.frameflow.studio.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class CaptionEditsTest {
    private val now = 9_000L
    private val trackIds = SequentialIds("track")
    private val cueIds = SequentialIds("q")
    private val base = emptyDocument().appendAssets(listOf(video("v1", 30_000_000)), 3_000_000, SequentialIds("c")::newId, 1_000)

    private fun cue(id: String, startUs: Long, endUs: Long, text: String = id) = TextClip(id, startUs, endUs - startUs, text)

    private fun withCues(vararg cues: TextClip) =
        base.copy(timeline = Timeline(base.timeline.tracks + Track("cc", TrackKind.CAPTIONS, texts = cues.toList(), captionStyle = CaptionStyle())))

    @Test
    fun addCaption_shortensToTheNextCue() {
        val doc = withCues(cue("a", 3_000_000, 5_000_000))

        val added = doc.addCaption(2_000_000, "b", "Hi", trackIds::newId, now).captions

        assertEquals(listOf("b", "a"), added.map { it.id })
        assertEquals(2_000_000L to 3_000_000L, added[0].startUs to added[0].endUs)
        assertEquals(TextClip.CAPTION_DEFAULT_US, doc.addCaption(6_000_000, "c", "", trackIds::newId, now).captions.last().durationUs)
    }

    @Test
    fun addCaption_createsTheCaptionTrack() {
        val added = base.addCaption(1_000_000, "a", "", trackIds::newId, now)

        assertEquals(CaptionStyle(), added.timeline.captionTrack?.captionStyle)
        assertEquals(listOf("a"), added.captions.map { it.id })
    }

    @Test
    fun cannotAddInsideACue() {
        val doc = withCues(cue("a", 3_000_000, 5_000_000))

        assertFalse(doc.canAddCaption(3_500_000))
        assertFalse(doc.canAddCaption(3_000_000))
        assertFalse(doc.canAddCaption(2_600_000), "less than half a second before the next cue")
        assertTrue(doc.canAddCaption(2_500_000))
        assertTrue(doc.canAddCaption(5_000_000))
        assertSame(doc, doc.addCaption(3_500_000, "b", "", trackIds::newId, now))
    }

    @Test
    fun setCaptionEnd_staysBeforeTheNextCue() {
        val doc = withCues(cue("a", 1_000_000, 2_000_000), cue("b", 3_000_000, 4_000_000))

        assertEquals(3_000_000L, doc.setCaptionEnd("a", 3_500_000, now).captions[0].endUs)
        assertEquals(1_000_000L + MIN_CLIP_US, doc.setCaptionEnd("a", 1_050_000, now).captions[0].endUs)
        assertEquals(2_000_000L, doc.setCaptionStart("b", 1_500_000, now).captions[1].startUs)
        assertEquals(4_000_000L, doc.setCaptionStart("b", 1_500_000, now).captions[1].endUs)
        assertSame(doc, doc.setCaptionEnd("nothing", 1_000_000, now))
    }

    @Test
    fun setCaptionText_cutsToThreeHundredCharacters() {
        val doc = withCues(cue("a", 1_000_000, 2_000_000))

        assertEquals("a".repeat(300), doc.setCaptionText("a", "a".repeat(400), now).captions.single().text)
        assertSame(doc, doc.setCaptionText("a", "a", now))
    }

    @Test
    fun shiftCaptions_neverMovesTheFirstBeforeZero() {
        val doc = withCues(cue("a", 300_000, 1_000_000), cue("b", 2_000_000, 3_000_000))

        assertEquals(listOf(0L, 1_700_000L), doc.shiftCaptions(-1_000_000, now).captions.map { it.startUs })
        assertEquals(listOf(400_000L, 2_100_000L), doc.shiftCaptions(100_000, now).captions.map { it.startUs })
        val atZero = doc.shiftCaptions(-300_000, now)
        assertSame(atZero, atZero.shiftCaptions(-100_000, now))
    }

    @Test
    fun setCaptionStyle_changesEveryCue() {
        val doc = withCues(cue("a", 0, 1_000_000))
        val style = CaptionStyle(style = TextStyle.CAPTION_DEFAULT.copy(colorArgb = 0xFFFFFF00.toInt()), position = CaptionPosition.TOP, offset = 0.1f)

        assertEquals(style, doc.setCaptionStyle(style, now).timeline.captionTrack?.captionStyle)
        assertSame(doc, doc.setCaptionStyle(CaptionStyle(offset = 2f), now))
        assertSame(base, base.setCaptionStyle(style, now), "no captions, nothing to style")
    }

    @Test
    fun importCaptions_replaceDropsTheOldCues() {
        val doc = withCues(cue("a", 0, 1_000_000))

        val imported = doc.importCaptions(listOf(Cue(5_000_000, 6_000_000, "New")), replace = true, cueIds::newId, trackIds::newId, now)

        assertEquals(listOf(TextClip("q1", 5_000_000, 1_000_000, "New")), imported.captions)
        assertEquals(CaptionStyle(), imported.timeline.captionTrack?.captionStyle)
    }

    @Test
    fun importCaptions_addMergesWithTheOverlapRule() {
        val doc = withCues(cue("a", 0, 2_000_000, "Old"))

        val merged = doc.importCaptions(
            listOf(Cue(1_500_000, 3_000_000, "B"), Cue(5_000_000, 6_000_000, "C")),
            replace = false,
            newId = cueIds::newId,
            newTrackId = trackIds::newId,
            nowMillis = now,
        ).captions

        assertEquals(
            listOf(1_500_000L to 3_000_000L, 5_000_000L to 6_000_000L),
            merged.drop(1).map { it.startUs to it.endUs },
        )
        assertEquals(TextClip("a", 0, 1_500_000, "Old").copy(id = merged[0].id), merged[0])
        assertEquals(listOf("Old", "B", "C"), merged.map { it.text })
    }

    @Test
    fun importCaptions_keepsTheIdsOfCuesThatDidNotChange() {
        val doc = withCues(cue("a", 0, 1_000_000, "Old"))

        val merged = doc.importCaptions(listOf(Cue(5_000_000, 6_000_000, "New")), replace = false, cueIds::newId, trackIds::newId, now).captions

        assertEquals(listOf("a", "q1"), merged.map { it.id })
    }

    @Test
    fun importCaptions_createsTheTrackWithTheDefaultStyle() {
        val imported = base.importCaptions(listOf(Cue(0, 1_000_000, "Hi")), replace = false, cueIds::newId, trackIds::newId, now)

        assertEquals(CaptionStyle(), imported.timeline.captionTrack?.captionStyle)
        assertEquals(TrackKind.CAPTIONS, imported.timeline.tracks.last().kind)
        assertNull(base.importCaptions(emptyList(), replace = true, cueIds::newId, trackIds::newId, now).timeline.captionTrack)
    }
}
