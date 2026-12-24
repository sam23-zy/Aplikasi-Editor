package com.frameflow.studio.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class ArtEditsTest {
    private val now = 9_000L
    private val trackIds = SequentialIds("track")

    private fun art(id: String, uri: String) =
        MediaAsset(id = id, uri = uri, kind = MediaKind.IMAGE, displayName = id, mimeType = "image/png", width = 1080, height = 1920)

    private val frame = art("f", "ff-frame:instant-1080x1920")
    private val card = art("k", "ff-bg:snow-1080x1920")

    /** A 10 s project: a 3 s photo "c1", then a 7 s video "c2". */
    private val base = emptyDocument().appendAssets(listOf(image("a"), video("b", 7_000_000)), 3_000_000, SequentialIds("c")::newId, 1_000)

    /** A 6 s project: a 3 s photo "c1", then a 3 s video "c2". */
    private val short = emptyDocument().appendAssets(listOf(image("a"), video("b", 3_000_000)), 3_000_000, SequentialIds("c")::newId, 1_000)

    private fun ProjectDocument.clip(id: String) = timeline.clips.single { it.id == id }

    @Test
    fun aFrameCoversThePictureToTheEnd() {
        val framed = base.addFrameOverlay(frame, atUs = 4_000_000, newId = "o1", newTrackId = trackIds::newId, nowMillis = now)

        val lane = framed.timeline.tracks.single { it.kind == TrackKind.OVERLAY }
        val clip = lane.clips.single()
        assertEquals("o1", clip.id)
        assertEquals(4_000_000L, clip.startUs)
        assertEquals(10_000_000L, clip.endUs)
        assertEquals(LayerPlacement(), clip.placement)
        assertEquals(listOf("a", "b", "f"), framed.assets.map { it.id })
        assertEquals(now, framed.updatedAtMillis)
    }

    @Test
    fun aFrameNearTheEndLastsThreeSeconds() {
        val framed = base.addFrameOverlay(frame, atUs = 9_800_000, newId = "o1", newTrackId = trackIds::newId, nowMillis = now)

        assertEquals(OVERLAY_PHOTO_US, framed.clip("o1").durationUs)
        assertEquals(9_800_000L, framed.clip("o1").startUs)
    }

    @Test
    fun aFrameFromTheStartCoversTheWholeProject() {
        val framed = base.addFrameOverlay(frame, atUs = 0, newId = "o1", newTrackId = trackIds::newId, nowMillis = now)

        assertEquals(0L, framed.clip("o1").startUs)
        assertEquals(10_000_000L, framed.clip("o1").durationUs)
    }

    @Test
    fun aFrameWithNoRoomChangesNothing() {
        val full = (1..3).fold(base) { doc, n -> doc.addOverlay(image("i$n"), 0, "x$n", trackIds::newId, now) }

        assertSame(full, full.addFrameOverlay(frame, atUs = 1_000_000, newId = "o1", newTrackId = trackIds::newId, nowMillis = now))
    }

    @Test
    fun aBackgroundCardGoesAfterTheClipUnderThePlayhead() {
        val carded = short.addBackgroundCard(card, atUs = 4_000_000, lengthUs = 3_000_000, newId = "k1", nowMillis = now)

        val main = carded.timeline.mainTrack!!
        assertEquals(listOf("c1", "c2", "k1"), main.clips.map { it.id })
        val added = carded.clip("k1")
        assertEquals(6_000_000L, added.startUs)
        assertEquals(3_000_000L, added.durationUs)
        assertEquals(0L, added.sourceStartUs)
        assertEquals("k", added.assetId)
        assertEquals(now, carded.updatedAtMillis)
    }

    @Test
    fun aBackgroundCardInTheFirstClipGoesSecond() {
        val carded = short.addBackgroundCard(card, atUs = 1_000_000, lengthUs = 2_000_000, newId = "k1", nowMillis = now)

        assertEquals(listOf("c1", "k1", "c2"), carded.timeline.mainTrack!!.clips.map { it.id })
        assertEquals(3_000_000L, carded.clip("k1").startUs)
        assertEquals(5_000_000L, carded.clip("c2").startUs)
    }

    @Test
    fun aBackgroundCardPastTheEndIsLast() {
        val carded = short.addBackgroundCard(card, atUs = 60_000_000, lengthUs = 2_000_000, newId = "k1", nowMillis = now)

        assertEquals(listOf("c1", "c2", "k1"), carded.timeline.mainTrack!!.clips.map { it.id })
    }

    @Test
    fun aBackgroundCardOnAnEmptyMainTrackIsFirst() {
        val carded = emptyDocument().addBackgroundCard(card, atUs = 0, lengthUs = 2_000_000, newId = "k1", nowMillis = now)

        val main = carded.timeline.mainTrack!!
        assertEquals(listOf("k1"), main.clips.map { it.id })
        assertEquals(0L, main.clips.single().startUs)
        assertEquals(2_000_000L, carded.durationUs)
    }

    @Test
    fun aKnownCardAssetIsReused() {
        val once = short.addBackgroundCard(card, atUs = 0, lengthUs = 2_000_000, newId = "k1", nowMillis = now)
        val twice = once.addBackgroundCard(card.copy(id = "k-again"), atUs = 0, lengthUs = 2_000_000, newId = "k2", nowMillis = now)

        assertEquals(listOf("a", "b", "k"), twice.assets.map { it.id })
        assertEquals("k", twice.clip("k2").assetId)
    }

    @Test
    fun aCardMustBeAPictureLongEnough() {
        assertSame(short, short.addBackgroundCard(audio("s", 2_000_000), atUs = 0, lengthUs = 2_000_000, newId = "k1", nowMillis = now))
        assertSame(short, short.addBackgroundCard(card, atUs = 0, lengthUs = MIN_CLIP_US - 1, newId = "k1", nowMillis = now))
    }

    @Test
    fun theCanvasColourMustBeOpaque() {
        val coloured = base.setCanvasColor(0xFF112233, now)

        assertEquals(0xFF112233, coloured.canvas.backgroundArgb)
        assertEquals(now, coloured.updatedAtMillis)
        assertSame(base, base.setCanvasColor(0x80112233, now))
        assertSame(base, base.setCanvasColor(0x1FF112233, now))
        assertSame(coloured, coloured.setCanvasColor(0xFF112233, now + 1), "the same colour changes nothing")
    }
}
