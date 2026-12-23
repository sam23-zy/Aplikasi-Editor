package com.frameflow.studio.core.media.render

import com.frameflow.studio.core.model.LayerPlacement
import kotlin.math.cos
import kotlin.math.sin

/** Where a placed picture goes in the frame, as a matrix for Media3's GL pipeline. */
object PlacementMatrix {
    /**
     * Column-major 4×4 matrix in NDC that moves a whole frame of [aspect] (width ÷ height) to
     * [placement]: T · A⁻¹ · R · A · S. S scales by placement.scale; A = diag(aspect, 1, 1);
     * R turns by −rotationDegrees (NDC y points up, and a placement turns clockwise);
     * T moves by (2·centerX − 1, 1 − 2·centerY). Opacity is not part of it.
     */
    fun of(placement: LayerPlacement, aspect: Float): FloatArray {
        val radians = Math.toRadians(-placement.rotationDegrees.toDouble())
        val cos = cos(radians).toFloat()
        val sin = sin(radians).toFloat()
        val scale = placement.scale
        return floatArrayOf(
            cos * scale, sin * aspect * scale, 0f, 0f,
            -sin * scale / aspect, cos * scale, 0f, 0f,
            0f, 0f, 1f, 0f,
            2f * placement.centerX - 1f, 1f - 2f * placement.centerY, 0f, 1f,
        )
    }
}
