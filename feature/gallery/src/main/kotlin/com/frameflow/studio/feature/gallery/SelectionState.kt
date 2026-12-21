package com.frameflow.studio.feature.gallery

/** Picked MediaStore ids in the order they were picked; an item's number is its position + 1. */
data class SelectionState(val ids: List<Long> = emptyList()) {

    val size: Int
        get() = ids.size

    /**
     * Picks [id], or unpicks it when already picked. With [max] = 1 a new pick replaces the old
     * one; otherwise picking past [max] is refused.
     */
    fun toggle(id: Long, max: Int): SelectionResult = when {
        id in ids -> SelectionResult.Changed(remove(id))
        max == 1 -> SelectionResult.Changed(SelectionState(listOf(id)))
        ids.size >= max -> SelectionResult.LimitReached
        else -> SelectionResult.Changed(SelectionState(ids + id))
    }

    /** 1-based pick number, or null when [id] is not picked. */
    fun orderOf(id: Long): Int? = ids.indexOf(id).takeIf { it >= 0 }?.plus(1)

    fun remove(id: Long): SelectionState = SelectionState(ids - id)

    /** Keeps only the ids still in [available], in pick order. */
    fun retainAll(available: Set<Long>): SelectionState =
        if (ids.all { it in available }) this else SelectionState(ids.filter { it in available })
}

sealed interface SelectionResult {
    data class Changed(val state: SelectionState) : SelectionResult

    data object LimitReached : SelectionResult
}
