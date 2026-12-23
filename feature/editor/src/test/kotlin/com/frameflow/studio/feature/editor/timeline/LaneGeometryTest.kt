package com.frameflow.studio.feature.editor.timeline

import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.Transition
import com.frameflow.studio.core.model.TransitionKind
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

    private fun lane(id: String, kind: TrackKind) = LaneUi(trackId = id, kind = kind, off = false, items = emptyList())
}
