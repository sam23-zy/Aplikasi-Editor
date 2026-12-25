package com.frameflow.studio.core.ai.cloud.photo

import kotlin.math.max
import kotlin.math.min

/**
 * Which photos Stability AI's upscalers are given, by their upright size. Upscale (the fast
 * upscaler, four times the size) takes photos up to 1 MP with each side 32–1536 px; Enhance (the
 * conservative upscaler, about 4 MP) takes photos up to 1 MP, each side at least 64 px and no
 * longer than 2.5 to 1. A larger photo is already large, so neither is offered for it.
 */
object UpscaleRules {
    const val MAX_PIXELS = 1_048_576
    val FAST_SIDES = 32..1536
    const val ENHANCE_MIN_SIDE = 64
    const val ENHANCE_MAX_ASPECT = 2.5f

    /** What Enhance sends when the person describes nothing. */
    const val DEFAULT_DESCRIPTION = "A high-quality photo"

    /** The longest description Enhance sends. */
    const val MAX_DESCRIPTION = 1000

    fun canUpscale(width: Int, height: Int): Boolean =
        width in FAST_SIDES && height in FAST_SIDES && width.toLong() * height <= MAX_PIXELS

    fun canEnhance(width: Int, height: Int): Boolean {
        val short = min(width, height)
        if (short < ENHANCE_MIN_SIDE || width.toLong() * height > MAX_PIXELS) return false
        return max(width, height).toDouble() / short <= ENHANCE_MAX_ASPECT
    }
}
