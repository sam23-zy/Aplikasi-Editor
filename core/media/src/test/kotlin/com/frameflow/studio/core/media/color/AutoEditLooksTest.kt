package com.frameflow.studio.core.media.color

import com.frameflow.studio.core.autoedit.ai.BuildingBlocks
import kotlin.test.assertEquals
import org.junit.Test

class AutoEditLooksTest {
    /** The looks the AI may choose are exactly the ones the renderer can draw. */
    @Test
    fun autoEditLooksAreTheBuiltInLooks() {
        assertEquals(BuiltInLooks.names.toSet(), BuildingBlocks.LOOKS.toSet())
    }
}
