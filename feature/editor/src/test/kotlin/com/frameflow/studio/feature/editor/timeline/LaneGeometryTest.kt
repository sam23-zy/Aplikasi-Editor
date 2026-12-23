package com.frameflow.studio.feature.editor.timeline

import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.TextClip
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.Transition
import com.frameflow.studio.core.model.TransitionKind
import com.frameflow.studio.core.model.TrimRange
import com.frameflow.studio.feature.editor.LaneItemUi
import com.frameflow.studio.feature.editor.LaneUi
import kotlin.test.assertEquals
import org.junit.Test

class LaneGeometryTest {

    @Test
    fun mainClipsAreDrawnBackToBackThroughTransitions() {
        val a = Clip("a", "x", startUs = 0, sourceStartUs = 0, sourceEndUs = 5_000_000)
        // 1 s into b: the overlap is 4..5 s, its middle 4.5 s.
        val b = Clip("b", "x", startUs = 4_000_000, sourceStartUs = 0, sourceEndUs = 3_000_000, transitionIn = Transition(TransitionKind.DISSOLVE, 1_000_000))
        // 0.5 s into c, an odd number of µs: both sides still meet.
        val c = Clip("c", "x", startUs = 6_499_999, sourceStartUs = 0, sourceEndUs = 2_000_000, transitionIn = Transition(TransitionKind.DISSOLVE, 500_001))

        val spans = mainClipSpans(listOf(a, b, c))

        assertEquals(listOf(0L until 4_500_000L, 4_500_000L until 6_749_999L, 6_749_999L until 8_499_999L), spans)
    }

    @Test
    fun clipsWithoutTransitionsKeepTheirTimes() {
        val a = Clip("a", "x", startUs = 0, sourceStartUs = 0, sourceEndUs = 2_000_000)
        val b = Clip("b", "x", startUs = 2_000_000, sourceStartUs = 0, sourceEndUs = 1_000_000)

        assertEquals(listOf(0L until 2_000_000L, 2_000_000L until 3_000_000L), mainClipSpans(listOf(a, b)))
    }

    @Test
    fun aMarkerNeedsRoomOnScreen() {
        // Clips of 2 s, 0.5 s and 2 s back to back: at 48 px a second the 0.5 s clip is 24 px wide.
        val clips = listOf(
            Clip("a", "x", startUs = 0, sourceStartUs = 0, sourceEndUs = 2_000_000),
            Clip("b", "x", startUs = 2_000_000, sourceStartUs = 0, sourceEndUs = 500_000),
            Clip("c", "x", startUs = 2_500_000, sourceStartUs = 0, sourceEndUs = 2_000_000),
        )
        val spans = mainClipSpans(clips)
        fun markers(pxPerSecond: Float) =
            boundaryMarkers(clips, spans, selectedId = null, xOf = { it / 1e6f * pxPerSecond }, markerPx = 20f, reachPx = 20f)

        // 24 px is room for a 20 px marker, and the middle third of the clip still selects it.
        assertEquals(listOf("b" to 8f, "c" to 8f), markers(48f).map { it.clipId to it.reachPx })
        assertEquals(96f, markers(48f).first().x)
        // At 36 px a second it is 18 px wide: no room.
        assertEquals(emptyList(), markers(36f))
        // Zoomed in, the whole reach.
        assertEquals(listOf(20f, 20f), markers(400f).map { it.reachPx })
    }

    @Test
    fun laneTopsStackInScreenOrder() {
        val lanes = listOf(
            lane("cc", TrackKind.CAPTIONS),
            lane("t1", TrackKind.TEXT),
            lane("m", TrackKind.MAIN),
            lane("a1", TrackKind.AUDIO),
            lane("a2", TrackKind.AUDIO),
        )

        assertEquals(listOf(0f, 40f, 80f, 140f, 180f), laneTops(lanes))
        assertEquals(216f, lanesHeight(lanes))
    }

    @Test
    fun snapPrefersTheNearerEdge() {
        // The start (1 s) is 50 ms from one target and the end (3 s) 20 ms from another: the end meets its target.
        assertEquals(1_020_000L, snap(startUs = 1_000_000, durationUs = 2_000_000, targets = listOf(950_000, 3_020_000), thresholdUs = 100_000))
        // With the end's target 80 ms away, the start meets its own.
        assertEquals(950_000L, snap(startUs = 1_000_000, durationUs = 2_000_000, targets = listOf(950_000, 3_080_000), thresholdUs = 100_000))
        assertEquals(2_150_000L, snapEdge(edgeUs = 2_100_000, targets = listOf(1_900_000, 2_150_000), thresholdUs = 100_000))
    }

    @Test
    fun nothingWithinTheThresholdLeavesItAlone() {
        assertEquals(1_000_000L, snap(startUs = 1_000_000, durationUs = 2_000_000, targets = listOf(800_000, 3_300_000), thresholdUs = 100_000))
        assertEquals(2_000_000L, snapEdge(edgeUs = 2_000_000, targets = listOf(2_200_000), thresholdUs = 100_000))
        assertEquals(2_000_000L, snapEdge(edgeUs = 2_000_000, targets = emptyList(), thresholdUs = 100_000))
    }

    @Test
    fun snapNeverMovesTheStartBeforeZero() {
        // The end (1.05 s) is 60 ms from 0.99 s, which it could meet only by starting before zero.
        assertEquals(50_000L, snap(startUs = 50_000, durationUs = 1_000_000, targets = listOf(990_000), thresholdUs = 100_000))
    }

    @Test
    fun snapTargetsSkipTheMovingItem() {
        val lanes = listOf(
            lane("t1", TrackKind.TEXT, item("x1", "t1", 3_200_000, 600_000)),
            lane("main", TrackKind.MAIN),
            lane("a1", TrackKind.AUDIO, item("m1", "a1", 1_000_000, 1_000_000), item("m2", "a1", 5_000_000, 1_500_000)),
        )

        val targets = snapTargets(
            lanes,
            mainSpans = listOf(0L until 4_000_000L, 4_000_000L until 9_000_000L),
            playheadUs = 2_500_000,
            lengthUs = 9_000_000,
            movingId = "m2",
        )

        // In order, once each: zero, m1, the playhead, x1, the main boundary, the end; never m2's 5 s or 6.5 s.
        assertEquals(listOf(0L, 1_000_000L, 2_000_000L, 2_500_000L, 3_200_000L, 3_800_000L, 4_000_000L, 9_000_000L), targets)
    }

    private fun lane(id: String, kind: TrackKind, vararg items: LaneItemUi) =
        LaneUi(trackId = id, kind = kind, off = false, items = items.toList())

    private fun item(id: String, trackId: String, startUs: Long, durationUs: Long) = LaneItemUi(
        id = id,
        trackId = trackId,
        startUs = startUs,
        durationUs = durationUs,
        label = id,
        clip = null,
        asset = null,
        text = TextClip(id, startUs = startUs, durationUs = durationUs, text = id),
        offline = false,
        trim = TrimRange(0, startUs + durationUs),
    )
}
