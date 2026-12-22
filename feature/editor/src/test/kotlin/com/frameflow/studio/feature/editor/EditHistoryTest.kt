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
