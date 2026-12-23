package com.frameflow.studio.core.media.render

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.GlMatrixTransformation
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.placementAt

/**
 * The clip's placement at each frame's time, after the fit into a frame of [aspect] (width ÷
 * height): its keyframes are read at the frame's time on the timeline, which Media3 gives every
 * effect. Added only when the clip moves, scales or turns its picture ([isNeeded]); its opacity is
 * the compositor's.
 */
@OptIn(UnstableApi::class)
class PlacementTransformation(private val clip: Clip, private val kind: MediaKind, private val aspect: Float) : GlMatrixTransformation {

    override fun getGlMatrixArray(presentationTimeUs: Long): FloatArray =
        PlacementMatrix.of(clip.placementAt(presentationTimeUs, kind), aspect)

    companion object {
        /** Whether [clip] has keyframes, or a placement that moves, scales or turns its picture. */
        fun isNeeded(clip: Clip): Boolean = clip.keyframes.isNotEmpty() || clip.placement.copy(opacity = 1f) != LayerPlacement()
    }
}
