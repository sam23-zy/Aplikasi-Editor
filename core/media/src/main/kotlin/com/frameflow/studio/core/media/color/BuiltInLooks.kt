package com.frameflow.studio.core.media.color

import java.util.concurrent.ConcurrentHashMap

/**
 * FRAMEFLOW's own looks. Each is a small function of the colour; the renderers use it baked
 * into a [Lut3d] like any imported look, so a built-in and an imported look behave the same.
 */
object BuiltInLooks {
    private val looks: Map<String, (FloatArray) -> Unit> = linkedMapOf(
        "vivid" to { c -> sat(c, 1.35f); contrast(c, 0.15f) },
        "warm" to { c -> gains(c, 1.06f, 1f, 0.92f); add(c, 0.02f, 0.02f, 0.02f) },
        "cool" to { c -> gains(c, 0.94f, 1f, 1.08f) },
        "film" to { c ->
            lift(c, 0.04f, 0.92f)
            contrast(c, 0.2f)
            split(c, shadows = floatArrayOf(-0.02f, 0.01f, 0.03f), highlights = floatArrayOf(0.03f, 0.01f, -0.02f))
        },
        "fade" to { c -> lift(c, 0.08f, 0.84f); sat(c, 0.75f) },
        "mono" to { c -> val l = luma(c); c[0] = l; c[1] = l; c[2] = l },
        "noir" to { c ->
            val l = luma(c)
            val toned = ColorMath.mix(l, ColorMath.smoothstep(0f, 1f, l), 0.6f)
            c[0] = toned; c[1] = toned; c[2] = toned
        },
        "teal_orange" to { c ->
            val push = 0.08f * (luma(c) - 0.5f)
            c[0] += push
            c[2] -= push
            sat(c, 1.1f)
        },
        "vintage" to { c -> lift(c, 0.05f, 0.9f); gains(c, 1.05f, 1f, 0.85f); sat(c, 0.85f) },
        "pastel" to { c -> lift(c, 0.1f, 0.85f); sat(c, 0.7f); gains(c, 1.03f, 0.99f, 1.02f) },
        "dusk" to { c ->
            split(c, shadows = floatArrayOf(0.04f, -0.02f, 0.06f), highlights = floatArrayOf(0.04f, 0.01f, -0.03f))
            contrast(c, 0.1f)
        },
        "matte" to { c -> lift(c, 0.06f, 0.86f); sat(c, 0.9f) },
    )

    private val baked = ConcurrentHashMap<String, Lut3d>()

    /** The looks in the order the Filters panel shows them. */
    val names: List<String> = looks.keys.toList()

    /** [name]'s table at [Lut3d.RENDER_SIZE], made the first time it is asked for; null for a name that is not a look. */
    fun lut(name: String): Lut3d? {
        if (name !in looks) return null
        return baked.getOrPut(name) { Lut3d.bake { pixel -> apply(name, pixel) } }
    }

    /** Applies [name] to [pixel] in place, ending in 0..1. An unknown name changes nothing. */
    fun apply(name: String, pixel: FloatArray) {
        val look = looks[name] ?: return
        look(pixel)
        for (i in 0..2) pixel[i] = pixel[i].coerceIn(0f, 1f)
    }

    private fun luma(c: FloatArray) = ColorMath.luma(c[0], c[1], c[2])

    private fun sat(c: FloatArray, k: Float) {
        val l = luma(c)
        for (i in 0..2) c[i] = l + (c[i] - l) * k
    }

    private fun lift(c: FloatArray, a: Float, b: Float) {
        for (i in 0..2) c[i] = a + c[i] * b
    }

    private fun gains(c: FloatArray, r: Float, g: Float, b: Float) {
        c[0] *= r
        c[1] *= g
        c[2] *= b
    }

    private fun add(c: FloatArray, r: Float, g: Float, b: Float) {
        c[0] += r
        c[1] += g
        c[2] += b
    }

    private fun contrast(c: FloatArray, k: Float) {
        for (i in 0..2) c[i] = ColorMath.mix(c[i], ColorMath.smoothstep(0f, 1f, c[i]), k)
    }

    /** Tints the shadows toward [shadows] and the highlights toward [highlights], by luma. */
    private fun split(c: FloatArray, shadows: FloatArray, highlights: FloatArray) {
        val l = luma(c)
        for (i in 0..2) c[i] += shadows[i] * (1f - l) + highlights[i] * l
    }
}
