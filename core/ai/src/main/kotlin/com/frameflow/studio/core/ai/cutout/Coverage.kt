package com.frameflow.studio.core.ai.cutout

import com.frameflow.studio.core.model.PhotoCutout

/** How much of a pixel a cut-out keeps, from the model's confidence. */
object Coverage {
    const val DEFAULT_FEATHER = PhotoCutout.DEFAULT_FEATHER
    const val DEFAULT_EDGE = 0f

    /**
     * A smoothstep around `0.5 − 0.4 × edge` (edge −1..1 grows or shrinks the subject), with a
     * half-width of `0.05 + 0.25 × feather` (feather 0..1 softens the edge).
     */
    fun alpha(confidence: Float, feather: Float, edge: Float): Float {
        if (confidence.isNaN()) return 0f
        val centre = 0.5f - 0.4f * edge.coerceIn(-1f, 1f)
        val half = 0.05f + 0.25f * feather.coerceIn(0f, 1f)
        val t = ((confidence - (centre - half)) / (2 * half)).coerceIn(0f, 1f)
        return t * t * (3 - 2 * t)
    }
}
