package com.frameflow.studio.feature.editor

import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ResolutionPreset
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

class EditHistoryTest {
    private fun doc(n: Int) = ProjectDocument(
        id = "p",
        name = "v$n",
        type = ProjectType.VIDEO,
        canvas = Canvas(AspectRatio.Portrait9x16, ResolutionPreset.P1080, 30),
        createdAtMillis = 1,
        updatedAtMillis = n.toLong(),
    )

    @Test
    fun undoAndRedo_walkBackAndForth() {
        val history = EditHistory()
        history.record(doc(1))
        history.record(doc(2))

        assertEquals(doc(2), history.undo(current = doc(3)))
        assertEquals(doc(1), history.undo(current = doc(2)))
        assertNull(history.undo(current = doc(1)))
        assertFalse(history.canUndo)
        assertEquals(doc(2), history.redo(current = doc(1)))
        assertEquals(doc(3), history.redo(current = doc(2)))
        assertNull(history.redo(current = doc(3)))
        assertTrue(history.canUndo)
    }

    @Test
    fun recording_clearsRedo() {
        val history = EditHistory()
        history.record(doc(1))
        history.undo(current = doc(2))
        assertTrue(history.canRedo)

        history.record(doc(1))

        assertFalse(history.canRedo)
    }

    @Test
    fun theOldestStepsAreDroppedPastTheLimit() {
        val history = EditHistory(limit = 2)
        (1..3).forEach { history.record(doc(it)) }

        assertEquals(doc(3), history.undo(current = doc(4)))
        assertEquals(doc(2), history.undo(current = doc(3)))
        assertNull(history.undo(current = doc(2)))
    }

    @Test
    fun sameKeyWithinASecondIsOneStep() {
        val history = EditHistory()
        history.record(doc(1), key = "type:t1", nowMillis = 10_000)
        history.record(doc(2), key = "type:t1", nowMillis = 10_600)
        history.record(doc(3), key = "type:t1", nowMillis = 11_500)

        assertEquals(doc(1), history.undo(current = doc(4)))
        assertFalse(history.canUndo)
    }

    @Test
    fun aPauseStartsANewStep() {
        val history = EditHistory()
        history.record(doc(1), key = "type:t1", nowMillis = 10_000)
        history.record(doc(2), key = "type:t1", nowMillis = 11_000)

        assertEquals(doc(2), history.undo(current = doc(3)))
        assertEquals(doc(1), history.undo(current = doc(2)))
    }

    @Test
    fun anotherKeyOrNoneStartsANewStep() {
        val history = EditHistory()
        history.record(doc(1), key = "type:t1", nowMillis = 10_000)
        history.record(doc(2), key = "type:t2", nowMillis = 10_100)
        history.record(doc(3), nowMillis = 10_200)
        history.record(doc(4), key = "type:t2", nowMillis = 10_300)

        assertEquals(doc(4), history.undo(current = doc(5)))
        assertEquals(doc(3), history.undo(current = doc(4)))
        assertEquals(doc(2), history.undo(current = doc(3)))
        assertEquals(doc(1), history.undo(current = doc(2)))
    }

    @Test
    fun breakCoalescingStartsANewStep() {
        val history = EditHistory()
        history.record(doc(1), key = "type:t1", nowMillis = 10_000)
        history.breakCoalescing()
        history.record(doc(2), key = "type:t1", nowMillis = 10_100)

        assertEquals(doc(2), history.undo(current = doc(3)))
        assertEquals(doc(1), history.undo(current = doc(2)))
    }

    @Test
    fun undoStartsANewStep() {
        val history = EditHistory()
        history.record(doc(1), key = "type:t1", nowMillis = 10_000)
        history.undo(current = doc(2))
        history.record(doc(1), key = "type:t1", nowMillis = 10_100)
        history.record(doc(3), key = "type:t1", nowMillis = 10_200)

        assertEquals(doc(1), history.undo(current = doc(4)))
        assertFalse(history.canUndo)
    }

    @Test
    fun droppingBackToAStepForgetsItAndWhatCameAfter() {
        val history = EditHistory()
        val added = doc(2)
        history.record(doc(1))
        history.record(added)
        history.record(doc(3), key = "type:t1", nowMillis = 10_000)

        assertTrue(history.dropBackTo(added))

        assertEquals(doc(1), history.undo(current = doc(2)))
        assertFalse(history.canUndo)
        assertFalse(history.dropBackTo(added), "a step no longer kept")
    }

    @Test
    fun clear_forgetsEverything() {
        val history = EditHistory()
        history.record(doc(1))
        history.record(doc(2))
        history.undo(current = doc(3))

        history.clear()

        assertFalse(history.canUndo)
        assertFalse(history.canRedo)
    }
}
