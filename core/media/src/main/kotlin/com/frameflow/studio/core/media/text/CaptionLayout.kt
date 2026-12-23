package com.frameflow.studio.core.media.text

import com.frameflow.studio.core.model.CaptionPosition
import com.frameflow.studio.core.model.CaptionStyle
import com.frameflow.studio.core.model.LayerPlacement

/** Where captions sit: centred across the frame, at their position and offset, never turned or scaled. */
object CaptionLayout {
    /**
     * The placement of a caption block [blockHeightFraction] of the frame's height tall: at the
     * bottom its lower edge is [CaptionStyle.offset] above the frame's, at the top its upper edge
     * that far below it, and in the middle the offset moves its centre down.
     */
    fun center(style: CaptionStyle, blockHeightFraction: Float): LayerPlacement {
        val half = blockHeightFraction / 2
        val centerY = when (style.position) {
            CaptionPosition.BOTTOM -> 1f - style.offset - half
            CaptionPosition.TOP -> style.offset + half
            CaptionPosition.MIDDLE -> 0.5f + style.offset
        }
        return LayerPlacement(centerX = 0.5f, centerY = centerY)
    }
}
