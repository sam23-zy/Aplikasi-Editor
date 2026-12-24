package com.frameflow.studio.core.model

import kotlin.math.roundToInt

/** The shapes the app draws. A shape's URI names its kind as `name.lowercase()`. */
enum class ShapeKind { RECT, ROUNDED, CIRCLE, TRIANGLE, STAR, HEART, LINE, ARROW }

/** How a shape looks: its kind, its colour (ARGB), and whether it is filled or only outlined. */
data class ShapeSpec(val kind: ShapeKind, val argb: Int, val filled: Boolean)

/** A picture the app draws at a size: a background card or a frame. */
data class SizedArt(val id: String, val width: Int, val height: Int)

data class ArtSize(val width: Int, val height: Int)

/** The sizes the app draws its pictures at. */
object ArtSizes {
    /** Stickers and shapes are square. */
    const val STICKER_PX = 1024

    /** Background cards and frames have this long side, and the canvas's shape. */
    const val LONG_SIDE = 1920

    /** The smallest and largest side a sized picture's URI may name. */
    const val MIN_SIDE = 16
    const val MAX_SIDE = 4096

    /** The canvas's shape with a long side of [LONG_SIDE] and an even short side: 9:16 gives 1080 × 1920. */
    fun forAspect(aspect: AspectRatio): ArtSize {
        val long = maxOf(aspect.width, aspect.height)
        val short = minOf(aspect.width, aspect.height)
        val shortPx = 2 * (LONG_SIDE.toDouble() * short / long / 2).roundToInt()
        return if (aspect.width >= aspect.height) ArtSize(LONG_SIDE, shortPx) else ArtSize(shortPx, LONG_SIDE)
    }
}
