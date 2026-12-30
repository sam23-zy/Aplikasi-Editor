package com.frameflow.studio.core.autoedit.ai

import com.frameflow.studio.core.autoedit.plan.PlanStyling
import com.frameflow.studio.core.autoedit.plan.photo
import com.frameflow.studio.core.autoedit.plan.video
import com.frameflow.studio.core.model.LayerPlacement
import kotlin.test.Test
import kotlin.test.assertEquals

class FocusFramingTest {
    @Test
    fun focusUsesTheUprightFrame() {
        // Stored 1920 × 1080 and turned a quarter: an upright 1080 × 1920 picture, filling 4:5 at ×1.42.
        val asset = video(width = 1920, height = 1080, rotation = 90).asset
        val scale = PlanStyling.fillScale(asset, 0.8f)

        val placement = FocusFraming.placement(asset, 0.8f, scale, 0.9f, 0.2f)

        // Across, it only just covers, so it stays centred; down, it moves as far as it can.
        assertEquals(0.5f, placement.centerX, 1e-3f)
        assertEquals(0.7111f, placement.centerY, 1e-3f)
        assertEquals(1.4222f, placement.scale, 1e-3f)
    }

    @Test
    fun centreFocusStaysCentred() {
        val asset = photo().asset
        val placement = FocusFraming.placement(asset, 0.8f, PlanStyling.fillScale(asset, 0.8f), 0.5f, 0.5f)

        assertEquals(0.5f, placement.centerX, 1e-6f)
        assertEquals(0.5f, placement.centerY, 1e-6f)
    }

    @Test
    fun aFrameThatDoesntFillStaysCentred() {
        // A 4:3 photo fitted into 9:16 leaves bands above and below: there is nowhere to move it.
        val asset = photo().asset
        for ((x, y) in listOf(0f to 0f, 1f to 1f, 0.2f to 0.9f)) {
            assertEquals(LayerPlacement(0.5f, 0.5f, 1f), FocusFraming.placement(asset, 9f / 16f, 1f, x, y))
        }
    }
}
