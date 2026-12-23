package com.frameflow.studio.core.model

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class PlacementEditsTest {
    private val now = 9_000L
    private val trackIds = SequentialIds("track")

    /** A 4 s photo overlay at 2–6 s. */
    private val overlay = Clip("o1", "i1", startUs = 2_000_000, sourceStartUs = 0, sourceEndUs = 4_000_000)

    /** A video overlay at 2–6 s playing source 1–9 s at double speed. */
    private val fast = Clip("ov2", "v2", startUs = 2_000_000, sourceStartUs = 1_000_000, sourceEndUs = 9_000_000, speed = 2f)
    private val title = TextClip("t1", startUs = 1_000_000, durationUs = 3_000_000, text = "Hi")
    private val sound = Clip("s1", "a1", startUs = 0, sourceStartUs = 0, sourceEndUs = 5_000_000)
    private val cue = TextClip("q1", startUs = 0, durationUs = 1_000_000, text = "Hey")
    private val left = LayerPlacement(centerX = 0f)
    private val right = LayerPlacement(centerX = 1f)

    /** A 10 s main video "c1", the photo overlay, the video overlay, a title, a sound and a caption cue. */
    private val base = emptyDocument()
        .appendAssets(listOf(video("v1", 10_000_000)), 3_000_000, SequentialIds("c")::newId, 1_000)
        .let { it.copy(assets = it.assets + image("i1") + video("v2", 20_000_000) + audio("a1", 60_000_000)) }
        .let {
            it.copy(
                timeline = Timeline(
                    it.timeline.tracks + listOf(
                        Track("ov", TrackKind.OVERLAY, clips = listOf(overlay)),
                        Track("ov2t", TrackKind.OVERLAY, clips = listOf(fast)),
                        Track("x1", TrackKind.TEXT, texts = listOf(title)),
                        Track("au", TrackKind.AUDIO, clips = listOf(sound)),
                        Track("cc", TrackKind.CAPTIONS, texts = listOf(cue), captionStyle = CaptionStyle()),
                    ),
                ),
            )
        }

    private fun ProjectDocument.clip(id: String) = timeline.clips.single { it.id == id }

    private fun ProjectDocument.text(id: String) = timeline.texts.single { it.id == id }

    private fun ProjectDocument.withClip(id: String, change: (Clip) -> Clip) = copy(
        timeline = Timeline(timeline.tracks.map { track -> track.copy(clips = track.clips.map { if (it.id == id) change(it) else it }) }),
    )

    private fun ProjectDocument.withText(id: String, change: (TextClip) -> TextClip) = copy(
        timeline = Timeline(timeline.tracks.map { track -> track.copy(texts = track.texts.map { if (it.id == id) change(it) else it }) }),
    )

    @Test
    fun toggle_addsAKeyframeWithTheCurrentPlacementThenRemovesIt() {
        val placed = base.withClip("o1") { it.copy(placement = LayerPlacement(scale = 0.5f)) }

        val added = placed.toggleKeyframe("o1", 3_000_000, now)
        assertEquals(listOf(Keyframe(1_000_000, LayerPlacement(scale = 0.5f))), added.clip("o1").keyframes)
        assertEquals(now, added.updatedAtMillis)

        val removed = added.toggleKeyframe("o1", 3_010_000, now)
        assertTrue(removed.clip("o1").keyframes.isEmpty(), "3.01 s is within 20 ms of the keyframe")
    }

    @Test
    fun toggle_outsideTheItemDoesNothing() {
        assertSame(base, base.toggleKeyframe("o1", 7_000_000, now))
        assertSame(base, base.toggleKeyframe("gone", 3_000_000, now))
    }

    @Test
    fun toggle_atFiftyKeyframesDoesNotAdd() {
        val full = base.withClip("o1") { it.copy(keyframes = List(MAX_KEYFRAMES) { i -> Keyframe(i * 10_000L, LayerPlacement()) }) }

        assertSame(full, full.toggleKeyframe("o1", 3_000_000, now))
        assertEquals(MAX_KEYFRAMES - 1, full.toggleKeyframe("o1", 2_000_000, now).clip("o1").keyframes.size, "removing still works")
    }

    @Test
    fun toggle_refusesSoundsAndCaptionCues() {
        assertSame(base, base.toggleKeyframe("s1", 1_000_000, now))
        assertSame(base, base.toggleKeyframe("q1", 500_000, now))
        assertTrue(!base.takesKeyframes("s1") && !base.takesKeyframes("q1"))
        assertTrue(base.takesKeyframes("c1") && base.takesKeyframes("o1") && base.takesKeyframes("ov2") && base.takesKeyframes("t1"))
    }

    @Test
    fun toggle_onATitleUsesTimeSinceItsStart() {
        val added = base.toggleKeyframe("t1", 2_500_000, now)

        assertEquals(listOf(Keyframe(1_500_000, LayerPlacement())), added.text("t1").keyframes)
    }

    @Test
    fun placement_withoutKeyframesIsTheItemsOwn() {
        val moved = LayerPlacement(centerX = 0.2f, scale = 0.4f, rotationDegrees = 30f, opacity = 0.6f)

        val placed = base.setItemPlacement("o1", moved, 3_000_000, now).setItemPlacement("t1", moved, 2_000_000, now)

        assertEquals(moved, placed.clip("o1").placement)
        assertTrue(placed.clip("o1").keyframes.isEmpty())
        assertEquals(moved, placed.text("t1").placement)
    }

    @Test
    fun placement_isClamped() {
        val placed = base.setItemPlacement("o1", LayerPlacement(scale = 50f, opacity = Float.NaN), 3_000_000, now)

        assertEquals(LayerPlacement(scale = LayerPlacement.MAX_SCALE), placed.clip("o1").placement)
    }

    @Test
    fun placement_withKeyframesUpdatesTheOneAtThePlayhead() {
        val keyed = base.withClip("o1") { it.copy(keyframes = listOf(Keyframe(0, left), Keyframe(1_000_000, right))) }

        val placed = keyed.setItemPlacement("o1", LayerPlacement(centerY = 0.9f), 3_010_000, now)

        assertEquals(listOf(Keyframe(0, left), Keyframe(1_000_000, LayerPlacement(centerY = 0.9f))), placed.clip("o1").keyframes)
        assertEquals(LayerPlacement(), placed.clip("o1").placement, "the clip's own placement stays")
    }

    @Test
    fun placement_withKeyframesElsewhereAddsOne() {
        val keyed = base.withClip("o1") { it.copy(keyframes = listOf(Keyframe(0, left), Keyframe(1_000_000, right))) }

        val placed = keyed.setItemPlacement("o1", LayerPlacement(centerY = 0.9f), 4_000_000, now)

        assertEquals(
            listOf(Keyframe(0, left), Keyframe(1_000_000, right), Keyframe(2_000_000, LayerPlacement(centerY = 0.9f))),
            placed.clip("o1").keyframes,
        )
    }

    @Test
    fun placement_withFiftyKeyframesAndNoneHereDoesNothing() {
        val full = base.withClip("o1") { it.copy(keyframes = List(MAX_KEYFRAMES) { i -> Keyframe(i * 10_000L, LayerPlacement()) }) }

        assertSame(full, full.setItemPlacement("o1", right, 3_000_000, now))
    }

    @Test
    fun placement_ofAMainClipKeepsFullOpacity() {
        val placed = base.setItemPlacement("c1", LayerPlacement(scale = 2f, opacity = 0.3f), 1_000_000, now)

        assertEquals(LayerPlacement(scale = 2f), placed.clip("c1").placement)
    }

    @Test
    fun placement_ofASoundOrACueDoesNothing() {
        assertSame(base, base.setItemPlacement("s1", right, 1_000_000, now))
        assertSame(base, base.setItemPlacement("q1", right, 500_000, now))
    }

    @Test
    fun videoKeyframesAreInSourceTime() {
        val added = base.toggleKeyframe("ov2", 3_000_000, now)

        assertEquals(3_000_000L, added.clip("ov2").keyframes.single().atUs, "1 s of source + 1 s of timeline at double speed")
        assertEquals(3_000_000L, fast.timelineUsOf(3_000_000, MediaKind.VIDEO))
        assertEquals(3_000_000L, fast.contentUsAt(3_000_000, MediaKind.VIDEO))
        assertEquals(1_000_000L, overlay.contentUsAt(3_000_000, MediaKind.IMAGE))
        assertEquals(3_000_000L, overlay.timelineUsOf(1_000_000, MediaKind.IMAGE))
    }

    @Test
    fun placementAt_followsTheKeyframesInTimelineTime() {
        val keyed = base.withClip("o1") { it.copy(keyframes = listOf(Keyframe(0, left, Easing.LINEAR), Keyframe(4_000_000, right))) }

        assertEquals(0.25f, keyed.placementAt("o1", 3_000_000)!!.centerX, 1e-5f)
        assertEquals(0.25f, keyed.clip("o1").placementAt(3_000_000, MediaKind.IMAGE).centerX, 1e-5f)
        assertNull(base.placementAt("s1", 1_000_000))
    }

    @Test
    fun easing_isSetOnTheKeyframeAtThePlayhead() {
        val keyed = base.withClip("o1") { it.copy(keyframes = listOf(Keyframe(0, left), Keyframe(1_000_000, right))) }

        val eased = keyed.setKeyframeEasing("o1", 2_990_000, Easing.LINEAR, now)

        assertEquals(listOf(Easing.SMOOTH, Easing.LINEAR), eased.clip("o1").keyframes.map { it.easing })
        assertSame(keyed, keyed.setKeyframeEasing("o1", 3_500_000, Easing.LINEAR, now), "no keyframe within 20 ms")
        assertEquals(Keyframe(1_000_000, right), keyed.keyframeAt("o1", 3_015_000))
        assertNull(keyed.keyframeAt("o1", 3_025_000))
    }

    @Test
    fun keyframeTimes_listOnlyThoseInsideTheItem() {
        val keyed = base.withClip("ov2") {
            it.copy(keyframes = listOf(Keyframe(500_000, left), Keyframe(3_000_000, right), Keyframe(9_500_000, left)))
        }

        assertEquals(listOf(3_000_000L), keyed.keyframeTimes("ov2"), "source 0.5 s and 9.5 s fall outside 1–9 s")
        assertTrue(base.keyframeTimes("s1").isEmpty())
    }

    @Test
    fun split_keepsTheMotionOnBothSides() {
        val keyed = base.withClip("o1") { it.copy(keyframes = listOf(Keyframe(0, left, Easing.LINEAR), Keyframe(4_000_000, right, Easing.LINEAR))) }

        val split = keyed.splitItem("o1", 4_000_000, "o2", now)

        val first = split.clip("o1")
        val second = split.clip("o2")
        assertEquals(listOf(Keyframe(0, left, Easing.LINEAR), Keyframe(2_000_000, LayerPlacement(centerX = 0.5f), Easing.LINEAR)), first.keyframes)
        assertEquals(listOf(Keyframe(0, LayerPlacement(centerX = 0.5f), Easing.LINEAR), Keyframe(2_000_000, right, Easing.LINEAR)), second.keyframes)
        val before = first.placementAt(3_999_000, MediaKind.IMAGE).centerX
        val after = second.placementAt(4_001_000, MediaKind.IMAGE).centerX
        assertTrue(abs(before - after) < 0.001f, "$before and $after meet at the cut")
    }

    @Test
    fun split_ofAVideoKeepsSourceTimes() {
        val keyed = base.withClip("ov2") { it.copy(keyframes = listOf(Keyframe(2_000_000, left, Easing.LINEAR), Keyframe(8_000_000, right))) }

        val split = keyed.splitItem("ov2", 4_000_000, "ov3", now)

        val cut = Keyframe(5_000_000, LayerPlacement(centerX = 0.5f), Easing.LINEAR)
        assertEquals(listOf(Keyframe(2_000_000, left, Easing.LINEAR), cut), split.clip("ov2").keyframes)
        assertEquals(listOf(cut, Keyframe(8_000_000, right)), split.clip("ov3").keyframes)
    }

    @Test
    fun split_withAllKeyframesBeforeTheCutAddsNoneToTheFirst() {
        val keys = listOf(Keyframe(0, left), Keyframe(1_000_000, right))
        val keyed = base.withClip("o1") { it.copy(keyframes = keys) }

        val split = keyed.splitItem("o1", 5_000_000, "o2", now)

        assertEquals(keys, split.clip("o1").keyframes)
        assertEquals(listOf(Keyframe(0, right)), split.clip("o2").keyframes, "the second part holds the last placement")
    }

    @Test
    fun split_withoutKeyframesAddsNone() {
        val split = base.splitItem("o1", 4_000_000, "o2", now)

        assertTrue(split.clip("o1").keyframes.isEmpty() && split.clip("o2").keyframes.isEmpty())
    }

    @Test
    fun split_ofAMainClipCarriesKeyframes() {
        val keyed = base.withClip("c1") { it.copy(keyframes = listOf(Keyframe(2_000_000, left, Easing.LINEAR), Keyframe(8_000_000, right))) }

        val split = keyed.splitItem("c1", 5_000_000, "c9", now)

        val cut = Keyframe(5_000_000, LayerPlacement(centerX = 0.5f), Easing.LINEAR)
        assertEquals(listOf(Keyframe(2_000_000, left, Easing.LINEAR), cut), split.clip("c1").keyframes)
        assertEquals(listOf(cut, Keyframe(8_000_000, right)), split.clip("c9").keyframes)
    }

    @Test
    fun split_ofATitleShiftsTheSecondPart() {
        val keyed = base.withText("t1") { it.copy(keyframes = listOf(Keyframe(0, left, Easing.LINEAR), Keyframe(3_000_000, right))) }

        val split = keyed.splitItem("t1", 2_500_000, "t2", now)

        assertEquals(listOf(Keyframe(0, left, Easing.LINEAR), Keyframe(1_500_000, LayerPlacement(centerX = 0.5f), Easing.LINEAR)), split.text("t1").keyframes)
        assertEquals(listOf(Keyframe(0, LayerPlacement(centerX = 0.5f), Easing.LINEAR), Keyframe(1_500_000, right)), split.text("t2").keyframes)
    }

    @Test
    fun trimStart_keepsPhotoKeyframesInPlace() {
        val keyed = base.withClip("o1") { it.copy(keyframes = listOf(Keyframe(3_000_000, right))) }

        val trimmed = keyed.trimItem("o1", TrimEdge.START, 1_000_000, now)

        val clip = trimmed.clip("o1")
        assertEquals(3_000_000L, clip.startUs)
        assertEquals(listOf(Keyframe(2_000_000, right)), clip.keyframes)
        assertEquals(listOf(5_000_000L), trimmed.keyframeTimes("o1"))
    }

    @Test
    fun trimStart_pastKeyframesKeepsTheMotion() {
        val keyed = base.withClip("o1") { it.copy(keyframes = listOf(Keyframe(0, left, Easing.LINEAR), Keyframe(4_000_000, right))) }

        val trimmed = keyed.trimItem("o1", TrimEdge.START, 2_000_000, now)

        assertEquals(listOf(Keyframe(0, LayerPlacement(centerX = 0.5f), Easing.LINEAR), Keyframe(2_000_000, right)), trimmed.clip("o1").keyframes)
    }

    @Test
    fun trimStart_outwardKeepsPhotoKeyframesInPlace() {
        val keyed = base.withClip("o1") { it.copy(keyframes = listOf(Keyframe(1_000_000, right))) }

        val trimmed = keyed.trimItem("o1", TrimEdge.START, -1_000_000, now)

        assertEquals(1_000_000L, trimmed.clip("o1").startUs)
        assertEquals(listOf(3_000_000L), trimmed.keyframeTimes("o1"))
    }

    @Test
    fun trimStart_keepsTitleKeyframesInPlace() {
        val keyed = base.withText("t1") { it.copy(keyframes = listOf(Keyframe(2_000_000, right))) }

        val trimmed = keyed.trimItem("t1", TrimEdge.START, 500_000, now)

        assertEquals(listOf(Keyframe(1_500_000, right)), trimmed.text("t1").keyframes)
        assertEquals(listOf(3_000_000L), trimmed.keyframeTimes("t1"))
    }

    @Test
    fun trimStart_keepsVideoKeyframesInSourceTime() {
        val keyed = base.withClip("ov2") { it.copy(keyframes = listOf(Keyframe(5_000_000, right))) }

        val trimmed = keyed.trimItem("ov2", TrimEdge.START, 1_000_000, now)

        assertEquals(listOf(Keyframe(5_000_000, right)), trimmed.clip("ov2").keyframes)
        assertEquals(listOf(4_000_000L), trimmed.keyframeTimes("ov2"), "the keyframe stays on its frame")
    }

    @Test
    fun speed_keepsVideoKeyframesOnTheirFrames() {
        val keyed = base.withClip("c1") { it.copy(keyframes = listOf(Keyframe(4_000_000, right))) }

        val faster = keyed.setClipSpeed("c1", 2f, now)

        assertEquals(4_000_000L, faster.clip("c1").keyframes.single().atUs)
        assertEquals(listOf(2_000_000L), faster.keyframeTimes("c1"))
    }

    @Test
    fun duplicate_copiesKeyframes() {
        val keys = listOf(Keyframe(0, left), Keyframe(1_000_000, right))
        val keyed = base.withClip("o1") { it.copy(keyframes = keys) }

        val copied = keyed.duplicateItem("o1", "o9", trackIds::newId, now)

        assertEquals(keys, copied.clip("o9").keyframes)
    }
}
