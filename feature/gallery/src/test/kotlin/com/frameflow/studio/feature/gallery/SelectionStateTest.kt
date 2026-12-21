package com.frameflow.studio.feature.gallery

import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import org.junit.Test

class SelectionStateTest {

    private fun SelectionState.pick(id: Long, max: Int = 100): SelectionState =
        assertIs<SelectionResult.Changed>(toggle(id, max)).state

    @Test
    fun itemsAreNumberedInTheOrderTheyWerePicked() {
        val state = SelectionState().pick(30).pick(10).pick(20)

        assertEquals(1, state.orderOf(30))
        assertEquals(2, state.orderOf(10))
        assertEquals(3, state.orderOf(20))
        assertNull(state.orderOf(99))
    }

    @Test
    fun removingAnItemRenumbersTheOnesAfterIt() {
        val state = SelectionState().pick(1).pick(2).pick(3).remove(2)

        assertEquals(listOf(1L, 3L), state.ids)
        assertEquals(2, state.orderOf(3))
    }

    @Test
    fun tappingAPickedItemAgainUnpicksIt() {
        val state = SelectionState().pick(1).pick(2).pick(1)

        assertEquals(listOf(2L), state.ids)
        assertEquals(1, state.orderOf(2))
    }

    @Test
    fun pickingPastTheLimitIsRefused() {
        val full = SelectionState().pick(1, max = 2).pick(2, max = 2)

        assertEquals(SelectionResult.LimitReached, full.toggle(3, max = 2))
        assertEquals(listOf(1L), assertIs<SelectionResult.Changed>(full.toggle(2, max = 2)).state.ids)
    }

    @Test
    fun singleChoiceReplacesThePreviousPick() {
        val state = SelectionState().pick(1, max = 1).pick(2, max = 1)

        assertEquals(listOf(2L), state.ids)
    }
}
