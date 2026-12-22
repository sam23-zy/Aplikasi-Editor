package com.frameflow.studio.feature.editor

import com.frameflow.studio.core.model.ProjectDocument

/**
 * Undo and redo for one editing session, in memory: each step is the whole document as it was,
 * which is cheap because documents share their unchanged parts. At most [limit] steps are kept;
 * the oldest go first. A new step clears redo.
 */
class EditHistory(private val limit: Int = 100) {
    private val undoSteps = ArrayDeque<ProjectDocument>()
    private val redoSteps = ArrayDeque<ProjectDocument>()

    val canUndo: Boolean get() = undoSteps.isNotEmpty()
    val canRedo: Boolean get() = redoSteps.isNotEmpty()

    /** Remembers [before], the document as it was just before an edit. */
    fun record(before: ProjectDocument) {
        push(undoSteps, before)
        redoSteps.clear()
    }

    /** The document to go back to, or null; [current] becomes the redo step. */
    fun undo(current: ProjectDocument): ProjectDocument? {
        val previous = undoSteps.removeLastOrNull() ?: return null
        push(redoSteps, current)
        return previous
    }

    /** The document to go forward to, or null; [current] becomes an undo step again. */
    fun redo(current: ProjectDocument): ProjectDocument? {
        val next = redoSteps.removeLastOrNull() ?: return null
        push(undoSteps, current)
        return next
    }

    fun clear() {
        undoSteps.clear()
        redoSteps.clear()
    }

    private fun push(steps: ArrayDeque<ProjectDocument>, document: ProjectDocument) {
        steps.addLast(document)
        while (steps.size > limit) steps.removeFirst()
    }
}
