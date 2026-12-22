package com.frameflow.studio.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class TransitionEditsTest {
    private val now = 9_000L

    /** Clips c1 3 s, c2 3 s and c3 1 s. */
    private val doc = emptyDocument().appendAssets(
        listOf(video("v1", 3_000_000), video("v2", 3_000_000), video("v3", 1_000_000)),
        3_000_000,
        SequentialIds("c")::newId,
        1_000,
    )

    private fun ProjectDocument.main() = timeline.mainTrack!!.clips

    @Test
    fun setTransition_isClampedToTheLimit() {
        val set = doc.setTransition("c3", Transition(TransitionKind.DISSOLVE, 2_000_000), now)

        assertEquals(Transition(TransitionKind.DISSOLVE, 500_000), set.main()[2].transitionIn)
        assertEquals(5_500_000L, set.main()[2].startUs)
        assertEquals(now, set.updatedAtMillis)
        assertEquals(1_500_000L, doc.transitionLimitUs("c2"))
        assertEquals(500_000L, doc.transitionLimitUs("c3"))
    }

    @Test
    fun firstClipHasNoLimit() {
        assertEquals(0L, doc.transitionLimitUs("c1"))
        assertEquals(0L, doc.transitionLimitUs("nothing"))
        assertSame(doc, doc.setTransition("c1", Transition(TransitionKind.SPIN), now))
    }

    @Test
    fun boundaryWithoutRoomHasNoLimit() {
        val short = emptyDocument().appendAssets(listOf(video("v1", 3_000_000), video("v2", 150_000)), 3_000_000, SequentialIds("c")::newId, 1_000)

        assertEquals(0L, short.transitionLimitUs("c2"))
        assertSame(short, short.setTransition("c2", Transition(TransitionKind.SPIN), now))
    }

    @Test
    fun setTransitionForAll_clampsEachBoundary() {
        val set = doc.setTransitionForAll(Transition(TransitionKind.SLIDE_LEFT, 1_000_000), now).main()

        assertEquals(listOf(null, 1_000_000L, 500_000L), set.map { it.transitionIn?.durationUs })
        assertEquals(TransitionKind.SLIDE_LEFT, set[1].transitionIn?.kind)
    }

    @Test
    fun setTransitionNullRemovesIt() {
        val set = doc.setTransitionForAll(Transition(TransitionKind.DISSOLVE), now)

        val removed = set.setTransition("c2", null, now)

        assertNull(removed.main()[1].transitionIn)
        assertEquals(3_000_000L, removed.main()[1].startUs)
        assertEquals(listOf(null, null, null), set.setTransitionForAll(null, now).main().map { it.transitionIn })
        assertSame(removed, removed.setTransition("c2", null, now))
    }
}
