package com.frameflow.studio.feature.editor.stage

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Which items (titles and overlays) the stage draws over the preview instead of the preview
 * itself. The title whose panel is open, and the item being moved on the stage, are left out of
 * the preview, so editing them never waits for a new composition; their stills are drawn instead.
 * An item let go keeps its still until the preview is ready with a composition that has it again,
 * so it never blinks.
 */
internal class LiveItems {
    /** [excluded]: left out of the preview; [shown]: drawn on the stage, [excluded] and those on their way back. */
    data class State(val excluded: Set<String> = emptySet(), val shown: Set<String> = emptySet())

    private var editing: String? = null
    private var moving: String? = null
    private val returning = LinkedHashSet<String>()
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** The title whose panel is open, or null as it closes. */
    fun edit(id: String?) {
        val before = editing
        editing = id
        letGo(before)
        publish()
    }

    /** The item being moved on the stage, or null as the fingers lift. */
    fun move(id: String?) {
        val before = moving
        moving = id
        letGo(before)
        publish()
    }

    /** The preview is ready with a composition that leaves out [excluded]: the rest it draws itself again. */
    fun previewHas(excluded: Set<String>) {
        if (returning.retainAll(excluded)) publish()
    }

    private fun letGo(id: String?) {
        if (id != null && id != editing && id != moving) returning += id
    }

    private fun publish() {
        val excluded = setOfNotNull(editing, moving)
        returning.removeAll(excluded)
        _state.value = State(excluded = excluded, shown = excluded + returning)
    }
}
