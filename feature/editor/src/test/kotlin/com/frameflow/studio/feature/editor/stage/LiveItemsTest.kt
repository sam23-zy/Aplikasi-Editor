package com.frameflow.studio.feature.editor.stage

import kotlin.test.assertEquals
import org.junit.Test

class LiveItemsTest {
    private val live = LiveItems()

    @Test
    fun anOpenPanelLeavesItsTextOut() {
        live.edit("t1")

        assertEquals(setOf("t1"), live.state.value.excluded)
        assertEquals(setOf("t1"), live.state.value.shown)
    }

    @Test
    fun aClosedPanelsTextStaysShownUntilThePreviewHasItAgain() {
        live.edit("t1")
        live.edit(null)
        assertEquals(emptySet(), live.state.value.excluded)
        assertEquals(setOf("t1"), live.state.value.shown)

        // A preview still built without it changes nothing.
        live.previewHas(excluded = setOf("t1"))
        assertEquals(setOf("t1"), live.state.value.shown)

        live.previewHas(excluded = emptySet())
        assertEquals(emptySet(), live.state.value.shown)
    }

    @Test
    fun aMoveDuringEditingKeepsItOutUntilBothEnd() {
        live.edit("t1")
        live.move("t1")
        live.move(null)
        assertEquals(setOf("t1"), live.state.value.excluded, "the panel is still open")

        live.edit(null)
        live.previewHas(excluded = emptySet())
        assertEquals(emptySet(), live.state.value.shown)
    }

    @Test
    fun takingATextOutAgainStopsItsReturn() {
        live.move("t1")
        live.move(null)
        live.edit("t1")

        assertEquals(setOf("t1"), live.state.value.excluded)
        live.previewHas(excluded = setOf("t1"))
        assertEquals(setOf("t1"), live.state.value.shown)
    }

    @Test
    fun anotherTextsPanelLetsTheFirstReturn() {
        live.edit("t1")
        live.edit("t2")

        assertEquals(setOf("t2"), live.state.value.excluded)
        assertEquals(setOf("t1", "t2"), live.state.value.shown)
        live.previewHas(excluded = setOf("t2"))
        assertEquals(setOf("t2"), live.state.value.shown)
    }
}
