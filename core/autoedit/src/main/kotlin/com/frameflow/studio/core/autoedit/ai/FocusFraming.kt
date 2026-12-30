package com.frameflow.studio.core.autoedit.ai

import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.MediaAsset
import kotlin.math.max
import kotlin.math.min

/** Where a picture sits so the AI's focus point is as near the frame's centre as it can be (design §8). */
internal object FocusFraming {
    /**
     * A placement at [scale] that moves the focus point (0–1 across the upright frame) as near the
     * centre as the filled frame allows, then by [driftX] and [driftY] where the picture still
     * covers the frame. A side the picture doesn't cover stays centred.
     */
    fun placement(
        asset: MediaAsset,
        canvasAspect: Float,
        scale: Float,
        focusX: Float,
        focusY: Float,
        driftX: Float = 0f,
        driftY: Float = 0f,
    ): LayerPlacement {
        if (asset.displayWidth <= 0 || asset.displayHeight <= 0 || canvasAspect <= 0f) return LayerPlacement(scale = scale)
        // The picture is first fitted inside the frame, then scaled: its drawn size in frame widths and heights.
        val ratio = asset.displayWidth.toFloat() / asset.displayHeight / canvasAspect
        val width = scale * min(1f, ratio)
        val height = scale * min(1f, 1f / ratio)
        return LayerPlacement(
            centerX = covering(0.5f - (focusX - 0.5f) * width + driftX, width),
            centerY = covering(0.5f - (focusY - 0.5f) * height + driftY, height),
            scale = scale,
        )
    }

    /** [center] kept where a picture [size] across still covers the frame on that side. */
    private fun covering(center: Float, size: Float): Float {
        val room = max(0f, (size - 1f) / 2f)
        return center.coerceIn(0.5f - room, 0.5f + room)
    }
}
