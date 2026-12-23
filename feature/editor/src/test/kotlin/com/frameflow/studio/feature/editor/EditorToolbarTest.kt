package com.frameflow.studio.feature.editor

import kotlin.test.assertEquals
import org.junit.Test

class EditorToolbarTest {
    @Test
    fun nothingSelected_offersOverlayAfterAdd() {
        assertEquals(
            listOf(Tool.SPLIT, Tool.ADD, Tool.OVERLAY, Tool.AUDIO, Tool.TEXT, Tool.CAPTIONS, Tool.RATIO),
            toolsFor(selection = null),
        )
    }
}
