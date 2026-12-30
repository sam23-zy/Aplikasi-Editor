package com.frameflow.studio.core.autoedit.ai

import com.frameflow.studio.core.autoedit.plan.photo
import com.frameflow.studio.core.autoedit.plan.video
import kotlin.test.Test
import kotlin.test.assertEquals

class EditClipTest {
    @Test
    fun clipsAreNumberedInPickOrderWithDateRanks() {
        val clips = EditClips.of(listOf(video(date = 300), photo(date = null), video(date = 100)))

        assertEquals(listOf(1, 2, 3), clips.map { it.number })
        assertEquals(listOf(2, null, 1), clips.map { it.dateRank })

        val sameDay = EditClips.of(listOf(photo(date = 500), photo(date = 500)))
        assertEquals(listOf(1, 2), sameDay.map { it.dateRank }, "a tie keeps pick order")
    }
}
