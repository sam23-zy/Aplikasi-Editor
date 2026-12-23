package com.frameflow.studio.core.media.text

/**
 * Pictures for Media3's overlay shader, which mixes `colour × alpha + video × (1 − alpha)`: it
 * wants straight colours, where Android bitmaps hold them premultiplied, and it filters between
 * neighbouring pixels, so a clear pixel's colour shows at the edges of what is drawn.
 */
internal object StraightAlpha {
    /**
     * Gives each fully clear pixel of [pixels] (straight ARGB, [width] × [height], as
     * `Bitmap.getPixels` reads them) the colour of its most opaque neighbour, still clear, so
     * filtering at an edge fades the colour there instead of darkening it toward black.
     */
    fun bleed(pixels: IntArray, width: Int, height: Int) {
        require(pixels.size == width * height) { "${pixels.size} pixels are not $width × $height" }
        val source = pixels.copyOf()
        for (y in 0 until height) {
            for (x in 0 until width) {
                val at = y * width + x
                if (alpha(source[at]) != 0) continue
                var best = 0
                var bestAlpha = 0
                for (ny in maxOf(0, y - 1)..minOf(height - 1, y + 1)) {
                    for (nx in maxOf(0, x - 1)..minOf(width - 1, x + 1)) {
                        val neighbour = source[ny * width + nx]
                        if (alpha(neighbour) > bestAlpha) {
                            best = neighbour
                            bestAlpha = alpha(neighbour)
                        }
                    }
                }
                if (bestAlpha > 0) pixels[at] = best and RGB
            }
        }
    }

    private fun alpha(argb: Int): Int = argb ushr 24

    private const val RGB = 0x00FFFFFF
}
