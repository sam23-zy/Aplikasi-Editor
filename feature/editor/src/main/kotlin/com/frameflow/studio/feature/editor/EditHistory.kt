package com.frameflow.studio.feature.editor

import com.frameflow.studio.core.model.ProjectDocument

/**
 * Undo and redo for one editing session, in memory: each step is the whole document as it was,
 * which is cheap because documents share their unchanged parts. At most [limit] steps are kept;
 * the oldest go first. A new step clears redo.
 *
 * Edits made in a run, such as typing, can share a step: one with the same key as the step before
 * it, less than [COALESCE_MILLIS] after the edit before it, joins that step. A pause, another key,
 * an undo or a redo, or [breakCoalescing] starts a new one.
 */
class EditHistory(private val limit: Int = 100) {
    private val undoSteps = ArrayDeque<ProjectDocument>()
    private val redoSteps = ArrayDeque<ProjectDocument>()
    private var runKey: String? = null
    private var runMillis = 0L

    val canUndo: Boolean get() = undoSteps.isNotEmpty()
    val canRedo: Boolean get() = redoSteps.isNotEmpty()

    /**
     * Remembers [before], the document as it was just before an edit, unless the edit continues a
     * run under the same [key] made at [nowMillis].
     */
    fun record(before: ProjectDocument, key: String? = null, nowMillis: Long = 0) {
        val joins = key != null && key == runKey && nowMillis - runMillis in 0 until COALESCE_MILLIS && undoSteps.isNotEmpty()
        runKey = key
        runMillis = nowMillis
        redoSteps.clear()
        if (!joins) push(undoSteps, before)
    }

    /** Ends the current run of edits: the next one is a step of its own. */
    fun breakCoalescing() {
        runKey = null
    }

    /** Whether the last step is a run under [key] that has not ended, however long ago it was added to. */
    fun continues(key: String): Boolean = key == runKey && undoSteps.isNotEmpty()

    /**
     * Forgets [step], when it is still kept, with every step after it and redo: for an edit that
     * is taken back as if it never happened. False when [step] is no longer kept.
     */
    fun dropBackTo(step: ProjectDocument): Boolean {
        val index = undoSteps.indexOfLast { it === step }
        if (index < 0) return false
        while (undoSteps.size > index) undoSteps.removeLast()
        redoSteps.clear()
        breakCoalescing()
        return true
    }

    /** The document to go back to, or null; [current] becomes the redo step. */
    fun undo(current: ProjectDocument): ProjectDocument? {
        breakCoalescing()
        val previous = undoSteps.removeLastOrNull() ?: return null
        push(redoSteps, current)
        return previous
    }

    /** The document to go forward to, or null; [current] becomes an undo step again. */
    fun redo(current: ProjectDocument): ProjectDocument? {
        breakCoalescing()
        val next = redoSteps.removeLastOrNull() ?: return null
        push(undoSteps, current)
        return next
    }

    fun clear() {
        undoSteps.clear()
        redoSteps.clear()
        breakCoalescing()
    }

    private fun push(steps: ArrayDeque<ProjectDocument>, document: ProjectDocument) {
        steps.addLast(document)
        while (steps.size > limit) steps.removeFirst()
    }

    private companion object {
        /** Edits under one key closer together than this share a step. */
        const val COALESCE_MILLIS = 1_000L
    }
}
