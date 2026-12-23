package com.frameflow.studio.core.media.effects

import com.frameflow.studio.core.model.ChromaKey
import com.frameflow.studio.core.model.LayerMask
import com.frameflow.studio.core.model.MaskShape
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The chroma key's and the mask's maths, worked out on the CPU: the reference
 * `frameflow_keymask.frag` mirrors line by line, and what the stage's still uses. Colours are RGB
 * in 0..1; picture positions are fractions (u, v) with v down.
 */
object KeyMaths {
    /** BT.601 chroma (Cb, Cr) of an RGB colour in 0..1. */
    fun chroma(r: Float, g: Float, b: Float): FloatArray =
        floatArrayOf(-0.168736f * r - 0.331264f * g + 0.5f * b, 0.5f * r - 0.418688f * g - 0.081312f * b)

    /** BT.601 chroma of an ARGB colour. */
    fun chroma(argb: Int): FloatArray =
        chroma((argb shr 16 and 0xFF) / 255f, (argb shr 8 and 0xFF) / 255f, (argb and 0xFF) / 255f)

    /** Opacity the key leaves: 0 on its colour, 1 far from it. */
    fun keyAlpha(r: Float, g: Float, b: Float, key: ChromaKey): Float {
        val k = keyUniforms(key)
        return smoothstep(k.edge, k.end, distance(chroma(r, g, b), k.chroma))
    }

    /** The colour with the key's cast moved toward grey, by spill × nearness to the key. */
    fun despill(rgb: FloatArray, key: ChromaKey): FloatArray {
        val k = keyUniforms(key)
        val d = distance(chroma(rgb[0], rgb[1], rgb[2]), k.chroma)
        val amount = k.spill * (1f - smoothstep(k.edge, k.spillEnd, d))
        val luma = 0.299f * rgb[0] + 0.587f * rgb[1] + 0.114f * rgb[2]
        return FloatArray(3) { rgb[it] + (luma - rgb[it]) * amount }
    }

    /**
     * The mask's opacity at picture fractions (u, v), v down, of a picture of [aspect] (its width
     * over its height). In mask space, p = turn(((u − cx)·aspect, v − cy), −rotation), measured in
     * picture heights.
     */
    fun maskAlpha(u: Float, v: Float, aspect: Float, mask: LayerMask): Float {
        val m = maskUniforms(mask, aspect)
        val qx = (u - m.center[0]) * aspect
        val qy = v - m.center[1]
        val px = qx * m.turn[0] - qy * m.turn[1]
        val py = qx * m.turn[1] + qy * m.turn[0]
        val halfX = m.size[0] / 2f
        val halfY = m.size[1] / 2f
        val inside = when (mask.shape) {
            // Keeps the side above the line.
            MaskShape.LINEAR -> -py
            MaskShape.MIRROR -> halfY - abs(py)
            MaskShape.CIRCLE -> (1f - hypot(px / halfX, py / halfY)) * min(halfX, halfY)
            MaskShape.RECTANGLE -> -roundedBoxDistance(px, py, halfX, halfY, m.radius)
        }
        val alpha = smoothstep(-m.feather, m.feather, inside)
        return if (m.invert) 1f - alpha else alpha
    }

    /** What the shader is given for a key. */
    class KeyUniforms(val chroma: FloatArray, val edge: Float, val end: Float, val spillEnd: Float, val spill: Float)

    fun keyUniforms(key: ChromaKey): KeyUniforms {
        val edge = 0.02f + 0.30f * key.strength
        return KeyUniforms(
            chroma = chroma(key.colorArgb),
            edge = edge,
            end = edge + 0.001f + 0.25f * key.softness,
            spillEnd = edge + 0.15f + 0.25f * key.softness,
            spill = key.spill,
        )
    }

    /**
     * What the shader is given for a mask on a picture of [aspect]: its [shape] (0 linear, 1
     * mirror, 2 circle, 3 rectangle), [center] as fractions, [size] in picture heights, [turn] as
     * cos and sin of −rotation, half its [feather] (at least 0.0001), the rectangle's corner
     * [radius] in picture heights, and whether it is [invert]ed.
     */
    class MaskUniforms(
        val shape: Int,
        val center: FloatArray,
        val size: FloatArray,
        val turn: FloatArray,
        val feather: Float,
        val radius: Float,
        val invert: Boolean,
    )

    fun maskUniforms(mask: LayerMask, aspect: Float): MaskUniforms {
        val size = floatArrayOf(mask.width * aspect, mask.height)
        val radians = Math.toRadians(-mask.rotationDegrees.toDouble())
        return MaskUniforms(
            shape = mask.shape.ordinal,
            center = floatArrayOf(mask.centerX, mask.centerY),
            size = size,
            turn = floatArrayOf(cos(radians).toFloat(), sin(radians).toFloat()),
            feather = max(mask.feather / 2f, 0.0001f),
            radius = mask.roundness * min(size[0], size[1]) / 2f,
            invert = mask.invert,
        )
    }

    /** GLSL's smoothstep. */
    fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun distance(a: FloatArray, b: FloatArray): Float = hypot(a[0] - b[0], a[1] - b[1])

    /** How far (x, y) is outside a box of half size (halfX, halfY) with corners of [radius]; negative inside. */
    private fun roundedBoxDistance(x: Float, y: Float, halfX: Float, halfY: Float, radius: Float): Float {
        val qx = abs(x) - halfX + radius
        val qy = abs(y) - halfY + radius
        return hypot(max(qx, 0f), max(qy, 0f)) + min(max(qx, qy), 0f) - radius
    }
}
