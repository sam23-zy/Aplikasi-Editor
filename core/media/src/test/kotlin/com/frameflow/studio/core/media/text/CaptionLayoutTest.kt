package com.frameflow.studio.core.media.text

import com.frameflow.studio.core.model.CaptionPosition
import com.frameflow.studio.core.model.CaptionStyle
import com.frameflow.studio.core.model.LayerPlacement
import kotlin.test.assertEquals
import org.junit.Test

class CaptionLayoutTest {
    @Test
    fun bottomSitsAboveTheOffset() {
        val placement = CaptionLayout.center(CaptionStyle(position = CaptionPosition.BOTTOM, offset = 0.08f), blockHeightFraction = 0.1f)

        // Its lower edge is 8% of the height above the bottom.
        assertEquals(1f - 0.08f - 0.05f, placement.centerY, 1e-6f)
        assertEquals(LayerPlacement(centerX = 0.5f, centerY = placement.centerY), placement)
    }

    @Test
    fun topSitsBelowTheOffset() {
        val placement = CaptionLayout.center(CaptionStyle(position = CaptionPosition.TOP, offset = 0.08f), blockHeightFraction = 0.1f)

        assertEquals(0.08f + 0.05f, placement.centerY, 1e-6f)
    }

    @Test
    fun middleCentres() {
        assertEquals(0.5f, CaptionLayout.center(CaptionStyle(position = CaptionPosition.MIDDLE, offset = 0f), 0.2f).centerY, 1e-6f)
        // The offset moves it down; a negative one up.
        assertEquals(0.6f, CaptionLayout.center(CaptionStyle(position = CaptionPosition.MIDDLE, offset = 0.1f), 0.2f).centerY, 1e-6f)
        assertEquals(0.4f, CaptionLayout.center(CaptionStyle(position = CaptionPosition.MIDDLE, offset = -0.1f), 0.2f).centerY, 1e-6f)
        assertEquals(0.5f, CaptionLayout.center(CaptionStyle(position = CaptionPosition.MIDDLE, offset = 0f), 0.2f).centerX, 1e-6f)
    }
}
