package com.frameflow.studio.core.media.render

import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.CaptionStyle
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.EditorState
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.TextClip
import com.frameflow.studio.core.model.Timeline
import com.frameflow.studio.core.model.Track
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.Transition
import com.frameflow.studio.core.model.TransitionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RenderPlannerTest {
    private val v1 = video("v1", 3_000_000)
    private val v2 = video("v2", 6_000_000)
    private val v3 = video("v3", 3_000_000)
    private val song = MediaAsset("s1", "content://media/external/audio/media/s1", MediaKind.AUDIO, "s1.m4a", durationUs = 60_000_000, hasAudio = true)

    private val c1 = Clip("c1", "v1", 0, 0, 3_000_000)
    private val c2 = Clip("c2", "v2", 0, 0, 3_000_000)
    private val c3 = Clip("c3", "v3", 0, 0, 3_000_000)
    private val dissolve = Transition(TransitionKind.DISSOLVE, 1_000_000)

    @Test
    fun oneClipIsOneMainLayer() {
        val plan = RenderPlanner.plan(document(listOf(c1)), emptySet())

        assertEquals(
            RenderPlan(
                lengthUs = 3_000_000,
                layers = listOf(VideoLayer(LayerRole.MAIN, listOf(MediaPiece(0, 3_000_000, c1, v1, 0, 3_000_000, null, emptyList(), true)))),
                audio = emptyList(),
                texts = emptyList(),
            ),
            plan,
        )
        assertFalse(plan.isLayered)
        assertTrue(plan.hasSound)
        assertFalse(plan.isEmpty)
    }

    @Test
    fun transitionPutsTheIncomingHeadOnTheTransitionLayer() {
        val doc = document(listOf(c1, c2.copy(transitionIn = dissolve)))
        val packed = doc.timeline.mainTrack!!.clips

        val plan = RenderPlanner.plan(doc, emptySet())

        assertEquals(5_000_000L, plan.lengthUs)
        assertEquals(listOf(LayerRole.TRANSITION, LayerRole.MAIN), plan.layers.map { it.role })
        assertTrue(plan.isLayered)
        val window = TransitionWindow(TransitionKind.DISSOLVE, startUs = 2_000_000, durationUs = 1_000_000, incoming = true)
        assertEquals(
            listOf(
                MediaPiece(0, 3_000_000, packed[0], v1, 0, 3_000_000, window.copy(incoming = false), listOf(GainRamp(2_000_000, 1_000_000, rising = false)), true),
                MediaPiece(3_000_000, 2_000_000, packed[1], v2, 1_000_000, 3_000_000, null, emptyList(), true),
            ),
            plan.layers[1].pieces,
        )
        assertEquals(
            listOf(
                GapPiece(0, 2_000_000),
                MediaPiece(2_000_000, 1_000_000, packed[1], v2, 0, 1_000_000, window, listOf(GainRamp(0, 1_000_000, rising = true)), true),
                GapPiece(3_000_000, 2_000_000),
            ),
            plan.layers[0].pieces,
        )
    }

    @Test
    fun headSourceFollowsSpeed() {
        val fast = c2.copy(sourceEndUs = 6_000_000, speed = 2f, transitionIn = dissolve)

        val plan = RenderPlanner.plan(document(listOf(c1, fast)), emptySet())

        val head = plan.layers[0].pieces.filterIsInstance<MediaPiece>().single()
        assertEquals(0L to 2_000_000L, head.sourceStartUs to head.sourceEndUs)
        val rest = plan.layers[1].pieces.filterIsInstance<MediaPiece>().last()
        assertEquals(2_000_000L to 6_000_000L, rest.sourceStartUs to rest.sourceEndUs)
    }

    @Test
    fun photosPlayFromZeroForTheirLength() {
        val photo = MediaAsset("p1", "content://media/external/images/media/p1", MediaKind.IMAGE, "p1.jpg", width = 100, height = 100)
        val still = Clip("c9", "p1", 0, 0, 3_000_000)

        val plan = RenderPlanner.plan(document(listOf(c1, still.copy(transitionIn = dissolve)), listOf(photo)), emptySet())

        val pieces = plan.layers.flatMap { it.pieces }.filterIsInstance<MediaPiece>().filter { it.asset == photo }
        assertEquals(listOf(0L to 1_000_000L, 0L to 2_000_000L), pieces.map { it.sourceStartUs to it.sourceEndUs })
        assertFalse(pieces.any { it.audible })
    }

    @Test
    fun offlineClipsBecomeGapsOfTheirLength() {
        val doc = document(listOf(c1, c2.copy(transitionIn = dissolve), c3))

        val offline = RenderPlanner.plan(doc, offlineAssetIds = setOf("v2"))

        assertEquals(listOf(LayerRole.MAIN), offline.layers.map { it.role })
        assertEquals(
            listOf(MediaPiece::class, GapPiece::class, MediaPiece::class),
            offline.layers.single().pieces.map { it::class },
        )
        assertEquals(listOf(0L, 3_000_000L, 5_000_000L), offline.layers.single().pieces.map { it.startUs })
        val missing = RenderPlanner.plan(doc.copy(assets = doc.assets.filter { it.id != "v1" }), emptySet())
        assertEquals(GapPiece(0, 3_000_000), missing.layers.last().pieces.first())
        assertTrue(RenderPlanner.plan(doc, setOf("v1", "v2", "v3")).isEmpty)
    }

    @Test
    fun everyLayerAndLaneCoversTheWholeLength() {
        val doc = document(
            listOf(c1, c2.copy(transitionIn = dissolve), c3.copy(transitionIn = dissolve.copy(kind = TransitionKind.SPIN))),
            listOf(song),
            Track("a1", TrackKind.AUDIO, listOf(Clip("m1", "s1", 1_000_000, 0, 1_000_000), Clip("m2", "s1", 4_000_000, 0, 9_000_000))),
        )

        val plan = RenderPlanner.plan(doc, emptySet())

        assertEquals(7_000_000L, plan.lengthUs)
        (plan.layers.map { it.pieces } + plan.audio.map { it.pieces }).forEach { pieces ->
            assertEquals(0L, pieces.first().startUs)
            pieces.zipWithNext { a, b -> assertEquals(a.startUs + a.durationUs, b.startUs) }
            assertEquals(plan.lengthUs, pieces.last().startUs + pieces.last().durationUs)
        }
    }

    @Test
    fun noTransitionLayerWithoutTransitions() {
        val plan = RenderPlanner.plan(document(listOf(c1, c2, c3)), emptySet())

        assertEquals(listOf(LayerRole.MAIN), plan.layers.map { it.role })
        assertFalse(plan.isLayered)
        assertTrue(plan.layers.single().pieces.all { it is MediaPiece && it.motion == null })
    }

    @Test
    fun crossfadeRampsOnBothSides() {
        val plan = RenderPlanner.plan(document(listOf(c1, c2.copy(transitionIn = dissolve))), emptySet())

        val outgoing = plan.layers[1].pieces.first() as MediaPiece
        val incoming = plan.layers[0].pieces.filterIsInstance<MediaPiece>().single()
        assertEquals(listOf(GainRamp(2_000_000, 1_000_000, rising = false)), outgoing.gain)
        assertEquals(listOf(GainRamp(0, 1_000_000, rising = true)), incoming.gain)
    }

    @Test
    fun fadeInContinuesFromTheHeadIntoTheRest() {
        val doc = document(listOf(c1, c2.copy(fadeInUs = 2_000_000, fadeOutUs = 500_000, transitionIn = Transition(TransitionKind.DISSOLVE, 500_000))))

        val plan = RenderPlanner.plan(doc, emptySet())

        val head = plan.layers[0].pieces.filterIsInstance<MediaPiece>().single()
        val rest = plan.layers[1].pieces.last() as MediaPiece
        assertEquals(2_500_000L to 3_000_000L, head.startUs to rest.startUs)
        assertEquals(setOf(GainRamp(0, 500_000, rising = true), GainRamp(0, 2_000_000, rising = true)), head.gain.toSet())
        assertEquals(setOf(GainRamp(-500_000, 2_000_000, rising = true), GainRamp(2_000_000, 500_000, rising = false)), rest.gain.toSet())
    }

    @Test
    fun audioIsCutAtTheEndWithItsFadeOutMovedBeforeTheCut() {
        val doc = document(
            listOf(c1, c2, c3),
            listOf(song),
            Track(
                "a1",
                TrackKind.AUDIO,
                listOf(Clip("m1", "s1", 1_000_000, 0, 2_000_000, fadeInUs = 500_000), Clip("m2", "s1", 7_000_000, 10_000_000, 16_000_000, fadeOutUs = 1_000_000)),
            ),
            Track("a2", TrackKind.AUDIO, listOf(Clip("m3", "s1", 9_000_000, 0, 1_000_000))),
        )

        val plan = RenderPlanner.plan(doc, emptySet())

        val m1 = doc.timeline.clips.single { it.id == "m1" }
        val m2 = doc.timeline.clips.single { it.id == "m2" }
        assertEquals(
            listOf(
                AudioLane(
                    "a1",
                    listOf(
                        GapPiece(0, 1_000_000),
                        MediaPiece(1_000_000, 2_000_000, m1, song, 0, 2_000_000, null, listOf(GainRamp(0, 500_000, rising = true)), true),
                        GapPiece(3_000_000, 4_000_000),
                        MediaPiece(7_000_000, 2_000_000, m2, song, 10_000_000, 12_000_000, null, listOf(GainRamp(1_000_000, 1_000_000, rising = false)), true),
                    ),
                ),
            ),
            plan.audio,
        )
    }

    @Test
    fun clipsAtVolumeZeroWithNoAudioLaneHaveNoSound() {
        val doc = document(listOf(c1.copy(volume = 0f)))

        assertFalse(RenderPlanner.plan(doc, emptySet()).hasSound)
    }

    @Test
    fun mutedTracksAreSilentAndHiddenTracksAreLeftOut() {
        val doc = document(
            listOf(c1),
            listOf(song),
            Track("a1", TrackKind.AUDIO, listOf(Clip("m1", "s1", 0, 0, 1_000_000)), muted = true),
            Track("a2", TrackKind.AUDIO, listOf(Clip("m2", "s1", 0, 0, 1_000_000, volume = 0f))),
            Track("x1", TrackKind.TEXT, texts = listOf(TextClip("t1", 0, 1_000_000, "Hi")), hidden = true),
            Track("cc", TrackKind.CAPTIONS, texts = listOf(TextClip("q1", 0, 1_000_000, "Cue")), captionStyle = CaptionStyle(), hidden = true),
        ).let { it.copy(timeline = Timeline(it.timeline.tracks.map { track -> if (track.kind == TrackKind.MAIN) track.copy(muted = true) else track })) }

        val plan = RenderPlanner.plan(doc, emptySet())

        assertFalse((plan.layers.single().pieces.single() as MediaPiece).audible)
        assertEquals(emptyList<AudioLane>(), plan.audio)
        assertEquals(emptyList<TextLane>(), plan.texts)
        assertFalse(plan.hasSound)
        val silentVideo = document(listOf(c1), listOf(v1.copy(id = "v9", hasAudio = false))).let { it.copy(timeline = Timeline(listOf(Track("main", TrackKind.MAIN, listOf(c1.copy(assetId = "v9")))))) }
        assertFalse(RenderPlanner.plan(silentVideo, emptySet()).hasSound)
    }

    @Test
    fun excludedTextsAreLeftOut() {
        val doc = document(
            listOf(c1),
            tracks = arrayOf(
                Track("x1", TrackKind.TEXT, texts = listOf(TextClip("t1", 0, 1_000_000, "One"), TextClip("t2", 1_000_000, 1_000_000, "Two"))),
                Track("x2", TrackKind.TEXT, texts = listOf(TextClip("t3", 0, 1_000_000, "Three"))),
                Track("cc", TrackKind.CAPTIONS, texts = listOf(TextClip("q1", 0, 1_000_000, "Cue")), captionStyle = CaptionStyle(offset = 0.1f)),
            ),
        )

        val plan = RenderPlanner.plan(doc, emptySet(), excludedIds = setOf("t1", "t3"))

        assertEquals(
            listOf(
                TextLane("x1", listOf(TextClip("t2", 1_000_000, 1_000_000, "Two")), captions = null),
                TextLane("cc", listOf(TextClip("q1", 0, 1_000_000, "Cue")), captions = CaptionStyle(offset = 0.1f)),
            ),
            plan.texts,
        )
    }

    @Test
    fun itemsPastTheEndAreLeftOut() {
        val doc = document(
            listOf(c1),
            listOf(song),
            Track("x1", TrackKind.TEXT, texts = listOf(TextClip("t1", 2_000_000, 4_000_000, "Cut"), TextClip("t2", 3_000_000, 1_000_000, "After"))),
            Track("a1", TrackKind.AUDIO, listOf(Clip("m1", "s1", 3_000_000, 0, 1_000_000))),
        )

        val plan = RenderPlanner.plan(doc, emptySet())

        assertEquals(listOf(TextLane("x1", listOf(TextClip("t1", 2_000_000, 1_000_000, "Cut")), null)), plan.texts)
        assertEquals(emptyList<AudioLane>(), plan.audio)
    }

    @Test
    fun selectionPlayheadAndNameDoNotChangeThePlan() {
        val doc = document(listOf(c1, c2.copy(transitionIn = dissolve)), listOf(song), Track("a1", TrackKind.AUDIO, listOf(Clip("m1", "s1", 0, 0, 1_000_000))))
        val moved = doc.copy(
            name = "Other",
            editorState = EditorState(playheadUs = 1_500_000, selectedClipId = "m1", timelineDpPerSecond = 80f),
            updatedAtMillis = 99,
        )

        assertEquals(RenderPlanner.plan(doc, emptySet()), RenderPlanner.plan(moved, emptySet()))
    }

    @Test
    fun plan_overlayLanesAreLayersAboveTheMainTopLaneFirst() {
        val doc = document(
            listOf(c1),
            listOf(photo("p1"), photo("p2")),
            Track("ovA", TrackKind.OVERLAY, listOf(Clip("o1", "p1", 0, 0, 1_000_000))),
            Track("ovB", TrackKind.OVERLAY, listOf(Clip("o2", "p2", 0, 0, 1_000_000))),
        )

        val plan = RenderPlanner.plan(doc, emptySet())

        // Later overlay tracks are higher layers, as the timeline draws them.
        assertEquals(listOf(LayerRole.OVERLAY, LayerRole.OVERLAY, LayerRole.MAIN), plan.layers.map { it.role })
        assertEquals(listOf("ovB", "ovA", null), plan.layers.map { it.trackId })
        assertEquals(
            listOf(MediaPiece(0, 1_000_000, Clip("o2", "p2", 0, 0, 1_000_000), photo("p2"), 0, 1_000_000, null, emptyList(), false), GapPiece(1_000_000, 2_000_000)),
            plan.layers[0].pieces,
        )
    }

    @Test
    fun plan_hiddenOverlayLaneIsNoLayer() {
        val doc = document(listOf(c1), listOf(photo("p1")), Track("ov", TrackKind.OVERLAY, listOf(Clip("o1", "p1", 0, 0, 1_000_000)), hidden = true))

        val plan = RenderPlanner.plan(doc, emptySet())

        assertEquals(listOf(LayerRole.MAIN), plan.layers.map { it.role })
        assertFalse(plan.isLayered)
    }

    @Test
    fun plan_cutsAnOverlayAtTheEnd() {
        val long = video("v4", 20_000_000)
        val overlay = Clip("o1", "v4", 3_000_000, 1_000_000, 11_000_000, speed = 2f)
        val doc = document(listOf(c2.copy(sourceEndUs = 6_000_000)), listOf(long), Track("ov", TrackKind.OVERLAY, listOf(overlay)))
        assertEquals(8_000_000L, overlay.endUs)

        val pieces = RenderPlanner.plan(doc, emptySet()).layers.first().pieces

        assertEquals(listOf(GapPiece(0, 3_000_000), MediaPiece(3_000_000, 3_000_000, overlay, long, 1_000_000, 7_000_000, null, emptyList(), true)), pieces)
    }

    @Test
    fun plan_offlineOverlayLeavesAGap() {
        val doc = document(
            listOf(c1),
            listOf(photo("p1"), photo("p2")),
            Track("ov", TrackKind.OVERLAY, listOf(Clip("o1", "p1", 0, 0, 1_000_000), Clip("o2", "p2", 1_000_000, 0, 1_000_000))),
        )

        val plan = RenderPlanner.plan(doc, offlineAssetIds = setOf("p1"))

        assertEquals(
            listOf(GapPiece(0, 1_000_000), MediaPiece(1_000_000, 1_000_000, Clip("o2", "p2", 1_000_000, 0, 1_000_000), photo("p2"), 0, 1_000_000, null, emptyList(), false), GapPiece(2_000_000, 1_000_000)),
            plan.layers.first().pieces,
        )
        assertEquals("nothing to show is no layer", listOf(LayerRole.MAIN), RenderPlanner.plan(doc, offlineAssetIds = setOf("p1", "p2")).layers.map { it.role })
    }

    @Test
    fun plan_leavesOutAnExcludedOverlay() {
        val doc = document(listOf(c1), listOf(photo("p1")), Track("ov", TrackKind.OVERLAY, listOf(Clip("o1", "p1", 0, 0, 1_000_000))))

        assertEquals(listOf(LayerRole.MAIN), RenderPlanner.plan(doc, emptySet(), excludedIds = setOf("o1")).layers.map { it.role })
    }

    @Test
    fun plan_projectWithAnOverlayIsLayered() {
        val doc = document(listOf(c1), listOf(photo("p1")), Track("ov", TrackKind.OVERLAY, listOf(Clip("o1", "p1", 0, 0, 1_000_000))))

        val plan = RenderPlanner.plan(doc, emptySet())

        assertTrue(plan.isLayered)
        assertEquals(listOf(LayerRole.OVERLAY, LayerRole.MAIN), plan.layers.map { it.role })
        assertFalse(plan.isEmpty)
    }

    @Test
    fun plan_overlaySoundIsAudibleUnlessSilenced() {
        val sounding = Clip("o1", "v3", 0, 0, 1_000_000)
        val heard = document(listOf(c1), tracks = arrayOf(Track("ov", TrackKind.OVERLAY, listOf(sounding))))
        val silenced = document(listOf(c1), tracks = arrayOf(Track("ov", TrackKind.OVERLAY, listOf(sounding.copy(volume = 0f)))))
        val mainMuted = heard.copy(timeline = Timeline(heard.timeline.tracks.map { if (it.kind == TrackKind.MAIN) it.copy(muted = true) else it }))

        assertTrue((RenderPlanner.plan(heard, emptySet()).layers.first().pieces.first() as MediaPiece).audible)
        assertFalse((RenderPlanner.plan(silenced, emptySet()).layers.first().pieces.first() as MediaPiece).audible)
        // Muting the main track silences only the main track.
        assertTrue((RenderPlanner.plan(mainMuted, emptySet()).layers.first().pieces.first() as MediaPiece).audible)
        assertTrue(RenderPlanner.plan(mainMuted, emptySet()).hasSound)
    }

    private fun photo(id: String) =
        MediaAsset(id, "content://media/external/images/media/$id", MediaKind.IMAGE, "$id.jpg", width = 1000, height = 1000)

    private fun video(id: String, durationUs: Long) =
        MediaAsset(id, "content://media/external/video/media/$id", MediaKind.VIDEO, "$id.mp4", durationUs = durationUs, width = 1920, height = 1080, hasAudio = true)

    private fun document(main: List<Clip>, extraAssets: List<MediaAsset> = emptyList(), vararg tracks: Track) = ProjectDocument(
        id = "p",
        name = "P",
        type = ProjectType.VIDEO,
        canvas = Canvas(AspectRatio.Portrait9x16, ResolutionPreset.P1080, frameRate = 30),
        assets = listOf(v1, v2, v3) + extraAssets,
        timeline = Timeline(listOf(Track("main", TrackKind.MAIN, main).packed()) + tracks),
        createdAtMillis = 1,
        updatedAtMillis = 1,
    )
}
