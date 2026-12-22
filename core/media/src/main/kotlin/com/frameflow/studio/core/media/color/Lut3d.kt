package com.frameflow.studio.core.media.color

import kotlin.math.floor

/**
 * A 3D colour table of [size]³ entries of 3 floats each, red index fastest, then green, then
 * blue: the order `.cube` files use. Entry (r, g, b) is the colour for input
 * (r, g, b) / (size − 1).
 */
class Lut3d(val size: Int, val data: FloatArray) {
    init {
        require(size >= 2) { "A table needs at least 2 entries per side" }
        require(data.size == size * size * size * 3) { "Expected ${size * size * size * 3} values, got ${data.size}" }
    }

    /** The colour for (r, g, b), interpolated between the 8 nearest entries; inputs are clamped to 0..1. */
    fun sample(r: Float, g: Float, b: Float, out: FloatArray) {
        val last = size - 1
        val pr = unit(r) * last
        val pg = unit(g) * last
        val pb = unit(b) * last
        val r0 = minOf(floor(pr).toInt(), last - 1)
        val g0 = minOf(floor(pg).toInt(), last - 1)
        val b0 = minOf(floor(pb).toInt(), last - 1)
        val fr = pr - r0
        val fg = pg - g0
        val fb = pb - b0
        val stepG = size * 3
        val stepB = size * size * 3
        val base = (b0 * size * size + g0 * size + r0) * 3
        for (c in 0..2) {
            val i = base + c
            val c00 = mix(data[i], data[i + 3], fr)
            val c10 = mix(data[i + stepG], data[i + stepG + 3], fr)
            val c01 = mix(data[i + stepB], data[i + stepB + 3], fr)
            val c11 = mix(data[i + stepB + stepG], data[i + stepB + stepG + 3], fr)
            out[c] = mix(mix(c00, c10, fg), mix(c01, c11, fg), fb)
        }
    }

    /** This table at [size] entries per side; the same table when it already has that size. */
    fun resampled(size: Int = RENDER_SIZE): Lut3d =
        if (size == this.size) this else bake(size) { pixel -> sample(pixel[0], pixel[1], pixel[2], pixel) }

    companion object {
        /** The size every look is drawn at. */
        const val RENDER_SIZE = 33

        /** A table made by running [look] on every grid input, in place. */
        fun bake(size: Int = RENDER_SIZE, look: (FloatArray) -> Unit): Lut3d {
            val data = FloatArray(size * size * size * 3)
            val pixel = FloatArray(3)
            val last = (size - 1).toFloat()
            var i = 0
            for (b in 0 until size) for (g in 0 until size) for (r in 0 until size) {
                pixel[0] = r / last
                pixel[1] = g / last
                pixel[2] = b / last
                look(pixel)
                data[i] = pixel[0]
                data[i + 1] = pixel[1]
                data[i + 2] = pixel[2]
                i += 3
            }
            return Lut3d(size, data)
        }

        fun identity(size: Int = RENDER_SIZE): Lut3d = bake(size) { }

        /** 0..1, with anything that is not a number taken as 0. */
        private fun unit(v: Float): Float = if (v > 0f) minOf(v, 1f) else 0f

        private fun mix(a: Float, b: Float, t: Float): Float = a + (b - a) * t
    }
}
