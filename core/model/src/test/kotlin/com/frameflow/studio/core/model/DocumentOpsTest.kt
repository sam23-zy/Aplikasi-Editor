package com.frameflow.studio.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class DocumentOpsTest {
    private val photoUs = 3_000_000L

    @Test
    fun appendAssets_placesClipsBackToBackOnTheMainTrack() {
        val ids = SequentialIds("c")
        val doc = emptyDocument().appendAssets(
            listOf(video("v1", 5_000_000), image("i1")),
            photoDurationUs = photoUs,
            newId = ids::newId,
            nowMillis = 2_000,
        )

        val clips = doc.timeline.mainTrack!!.clips
        assertEquals(listOf(0L, 5_000_000L), clips.map { it.startUs })
        assertEquals(listOf(5_000_000L, 3_000_000L), clips.map { it.durationUs })
        assertEquals(listOf("v1", "i1"), clips.map { it.assetId })
        assertEquals(8_000_000L, doc.durationUs)
        assertEquals(2, doc.assets.size)
        assertEquals(2_000L, doc.updatedAtMillis)
    }

    @Test
    fun appendAssets_appendsAfterExistingClips() {
        val ids = SequentialIds("c")
        val doc = emptyDocument()
            .appendAssets(listOf(video("v1", 2_000_000)), photoUs, ids::newId, 2_000)
            .appendAssets(listOf(video("v2", 1_000_000)), photoUs, ids::newId, 3_000)

        assertEquals(listOf(0L, 2_000_000L), doc.timeline.mainTrack!!.clips.map { it.startUs })
    }

    @Test
    fun removeClip_closesTheGapOnTheMainTrack() {
        val ids = SequentialIds("c")
        val doc = emptyDocument().appendAssets(
            listOf(video("v1", 1_000_000), video("v2", 2_000_000), video("v3", 4_000_000)),
            photoUs, ids::newId, 2_000,
        ).withEditorState(EditorState(playheadUs = 0, selectedClipId = "c2"))

        val result = doc.removeClip("c2", nowMillis = 5_000)

        val clips = result.timeline.mainTrack!!.clips
        assertEquals(listOf("c1", "c3"), clips.map { it.id })
        assertEquals(1_000_000L, clips[1].startUs)
        assertEquals(5_000_000L, result.durationUs)
        assertNull(result.editorState.selectedClipId)
        assertEquals(5_000L, result.updatedAtMillis)
    }

    @Test
    fun insertClip_undoesARemovalInPlace() {
        val ids = SequentialIds("c")
        val doc = emptyDocument().appendAssets(
            listOf(video("v1", 1_000_000), video("v2", 2_000_000), video("v3", 4_000_000)),
            photoUs, ids::newId, 2_000,
        )
        val removed = doc.timeline.mainTrack!!.clips[1]

        val result = doc.removeClip("c2", nowMillis = 5_000).insertClip(removed, index = 1, nowMillis = 6_000)

        assertEquals(doc.timeline, result.timeline)
        assertEquals(6_000L, result.updatedAtMillis)
    }

    @Test
    fun insertClip_keepsTheIndexInRangeAndIgnoresAClipAlreadyThere() {
        val ids = SequentialIds("c")
        val doc = emptyDocument().appendAssets(
            listOf(video("v1", 1_000_000), video("v2", 2_000_000)),
            photoUs, ids::newId, 2_000,
        )
        val last = doc.timeline.mainTrack!!.clips[1]
        val withoutLast = doc.removeClip(last.id, nowMillis = 3_000)

        assertEquals(listOf("c1", "c2"), withoutLast.insertClip(last, index = 9, nowMillis = 4_000).timeline.clips.map { it.id })
        assertEquals(doc, doc.insertClip(last, index = 0, nowMillis = 4_000))
    }

    @Test
    fun relinkAsset_clampsClipsToAShorterReplacement() {
        val ids = SequentialIds("c")
        val doc = emptyDocument().appendAssets(
            listOf(video("v1", 10_000_000), video("v2", 1_000_000)),
            photoUs, ids::newId, 2_000,
        )

        val result = doc.relinkAsset("v1", video("new", 4_000_000), nowMillis = 9_000)

        val asset = result.asset("v1")!!
        assertEquals("content://media/external/video/media/new", asset.uri)
        val clip = result.timeline.mainTrack!!.clips.first()
        assertEquals(4_000_000L, clip.sourceEndUs)
        assertEquals(4_000_000L, result.timeline.mainTrack!!.clips[1].startUs)
    }

    @Test
    fun relinkAsset_shortensAudioClipsToo() {
        val song = audio("s1", 10_000_000)
        val audioTrack = Track("a1", TrackKind.AUDIO, listOf(Clip("m1", "s1", startUs = 0, sourceStartUs = 2_000_000, sourceEndUs = 10_000_000)))
        val doc = emptyDocument().copy(assets = listOf(song), timeline = Timeline(listOf(audioTrack)))

        val clip = doc.relinkAsset("s1", audio("new", 5_000_000), nowMillis = 9_000).timeline.clips.single()

        assertEquals(2_000_000L to 5_000_000L, clip.sourceStartUs to clip.sourceEndUs)
    }

    @Test
    fun relinkAsset_rejectsADifferentKind() {
        val doc = emptyDocument().appendAssets(listOf(video("v1", 1_000_000)), photoUs, SequentialIds()::newId, 2_000)

        assertFailsWith<IllegalArgumentException> {
            doc.relinkAsset("v1", image("img"), nowMillis = 3_000)
        }
    }

    @Test
    fun renamed_trimsTheName() {
        val result = emptyDocument().renamed("  Holiday  ", nowMillis = 4_000)

        assertEquals("Holiday", result.name)
        assertEquals(4_000L, result.updatedAtMillis)
    }

    @Test
    fun withEditorState_doesNotChangeTheEditTime() {
        val result = emptyDocument().withEditorState(EditorState(playheadUs = 42))

        assertEquals(42L, result.editorState.playheadUs)
        assertEquals(1_000L, result.updatedAtMillis)
    }
}
