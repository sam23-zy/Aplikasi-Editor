package com.frameflow.studio.core.media.color

import com.frameflow.studio.core.model.HslBand
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * The colour pipeline, on gamma-encoded RGB in 0..1. This is the reference: the GPU shader
 * (`frameflow_grade.frag`) mirrors it step by step, and device tests hold the two together.
 *
 * Steps, in order: sharpen ([sharpen], needs the neighbouring pixels), then in [apply] exposure,
 * white balance, contrast, highlights and shadows, whites and blacks, brightness, HSL,
 * saturation, curves, look, vignette, and a final clamp. A step at 0 is skipped: it would change
 * nothing.
 */
object ColorMath {
    private val HUE_CENTRES = HslBand.entries.map { it.centerDegrees }.toFloatArray()
    private val SQRT2 = sqrt(2f)

    fun luma(r: Float, g: Float, b: Float): Float = 0.2126f * r + 0.7152f * g + 0.0722f * b

    /** Gains that warm ([temperature] > 0) or tint toward magenta ([tint] > 0) without changing a grey's luma. */
    fun whiteBalanceGains(temperature: Float, tint: Float): FloatArray {
        val r = 1f + 0.2f * temperature + 0.1f * tint
        val g = 1f - 0.2f * tint
        val b = 1f - 0.2f * temperature + 0.1f * tint
        val l = luma(r, g, b)
        return floatArrayOf(r / l, g / l, b / l)
    }

    /** Step 1: moves the pixel away from the mean luma of its 3×3 block, [neighbourhoodLuma]. */
    fun sharpen(pixel: FloatArray, neighbourhoodLuma: Float, amount: Float) {
        if (amount == 0f) return
        val d = (luma(pixel[0], pixel[1], pixel[2]) - neighbourhoodLuma) * 2f * amount
        pixel[0] += d
        pixel[1] += d
        pixel[2] += d
    }

    /** Every step after sharpening, in place. [x] and [y] place the pixel in the output frame, 0..1, y down. */
    fun apply(pixel: FloatArray, x: Float, y: Float, grade: PreparedGrade) {
        if (grade.isIdentity) return
        val a = grade.grade.adjustments

        if (a.exposure != 0f) scale(pixel, grade.exposureGain)

        if (a.temperature != 0f || a.tint != 0f) {
            val gains = grade.whiteBalance
            pixel[0] *= gains[0]
            pixel[1] *= gains[1]
            pixel[2] *= gains[2]
        }

        val k = a.contrast
        if (k > 0f) {
            for (i in 0..2) pixel[i] = mix(pixel[i], smoothstep(0f, 1f, pixel[i]), k)
        } else if (k < 0f) {
            for (i in 0..2) pixel[i] = mix(pixel[i], 0.5f + (pixel[i] - 0.5f) * 0.5f, -k)
        }

        if (a.highlights != 0f || a.shadows != 0f) {
            val l = luma(pixel[0], pixel[1], pixel[2]).coerceIn(0f, 1f)
            val lift = 0.35f * (a.shadows * (1f - smoothstep(0f, 0.6f, l)) + a.highlights * smoothstep(0.4f, 1f, l))
            for (i in 0..2) pixel[i] += lift
        }

        if (a.whites != 0f || a.blacks != 0f) {
            val black = -0.1f * a.blacks
            val white = 1f - 0.2f * a.whites
            for (i in 0..2) pixel[i] = (pixel[i] - black) / (white - black)
        }

        if (a.brightness != 0f) {
            for (i in 0..2) pixel[i] = maxOf(pixel[i], 0f).pow(grade.brightnessExponent)
        }

        if (grade.hslOn) shiftHsl(pixel, grade.hsl)

        if (a.saturation != 0f) {
            val l = luma(pixel[0], pixel[1], pixel[2])
            for (i in 0..2) pixel[i] = l + (pixel[i] - l) * (1f + a.saturation)
        }

        grade.curves?.apply(pixel)

        val lut = grade.lut
        if (lut != null) {
            val looked = FloatArray(3)
            lut.sample(pixel[0], pixel[1], pixel[2], looked)
            for (i in 0..2) pixel[i] = mix(pixel[i], looked[i], grade.filterIntensity)
        }

        if (a.vignette != 0f) {
            val dx = (x - 0.5f) * 2f
            val dy = (y - 0.5f) * 2f
            val r = sqrt(dx * dx + dy * dy) / SQRT2
            scale(pixel, 1f + 0.8f * a.vignette * smoothstep(0.35f, 1f, r))
        }

        for (i in 0..2) pixel[i] = clamp01(pixel[i])
    }

    /** Step 8: the shift of the two band centres around the pixel's hue, blended by where it lies between them. */
    private fun shiftHsl(pixel: FloatArray, shifts: FloatArray) {
        val r = clamp01(pixel[0])
        val g = clamp01(pixel[1])
        val b = clamp01(pixel[2])
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val l = (max + min) / 2f
        val d = max - min
        var h = 0f
        var s = 0f
        if (d > 1e-6f) {
            s = minOf(d / maxOf(1f - abs(2f * l - 1f), 1e-6f), 1f)
            h = when (max) {
                r -> 60f * mod((g - b) / d, 6f)
                g -> 60f * ((b - r) / d + 2f)
                else -> 60f * ((r - g) / d + 4f)
            }
            h = mod(h, 360f)
        }

        var dh = 0f
        var ds = 0f
        var dl = 0f
        val bands = HUE_CENTRES.size
        for (i in 0 until bands) {
            val from = HUE_CENTRES[i]
            val to = if (i == bands - 1) 360f else HUE_CENTRES[i + 1]
            if (h >= from && h < to) {
                val f = (h - from) / (to - from)
                val next = (i + 1) % bands
                dh = mix(shifts[i * 3], shifts[next * 3], f)
                ds = mix(shifts[i * 3 + 1], shifts[next * 3 + 1], f)
                dl = mix(shifts[i * 3 + 2], shifts[next * 3 + 2], f)
            }
        }

        val hue = h + 30f * dh
        val sat = clamp01(s * (1f + ds))
        val lum = clamp01(l + 0.25f * dl * s)
        val chroma = (1f - abs(2f * lum - 1f)) * sat
        val offsets = floatArrayOf(0f, 4f, 2f)
        for (i in 0..2) {
            val k = (abs(mod(hue / 60f + offsets[i], 6f) - 3f) - 1f).coerceIn(0f, 1f)
            pixel[i] = lum + chroma * (k - 0.5f)
        }
    }

    private fun scale(pixel: FloatArray, k: Float) {
        pixel[0] *= k
        pixel[1] *= k
        pixel[2] *= k
    }

    internal fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    internal fun mix(a: Float, b: Float, t: Float): Float = a * (1f - t) + b * t

    /** GLSL's mod: x − y·floor(x / y), never negative for a positive [y]. */
    private fun mod(x: Float, y: Float): Float = x - y * floor(x / y)

    private fun clamp01(v: Float): Float = if (v > 0f) minOf(v, 1f) else 0f
}
