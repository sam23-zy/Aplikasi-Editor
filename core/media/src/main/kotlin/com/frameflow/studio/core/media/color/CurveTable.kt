package com.frameflow.studio.core.media.color

import com.frameflow.studio.core.model.CurvePoint
import com.frameflow.studio.core.model.ToneCurves
import kotlin.math.floor
import kotlin.math.sqrt

/**
 * Tone curves as 256-entry tables, one per channel, with the master curve folded in:
 * `red[i] = red(master(i / 255))`.
 */
class CurveTable(val red: FloatArray, val green: FloatArray, val blue: FloatArray) {

    /** Each channel, clamped to 0..1, read from its table with linear interpolation. */
    fun apply(pixel: FloatArray) {
        pixel[0] = lookUp(red, pixel[0])
        pixel[1] = lookUp(green, pixel[1])
        pixel[2] = lookUp(blue, pixel[2])
    }

    companion object {
        const val ENTRIES = 256

        /** The tables for [curves], or null when they change nothing. */
        fun of(curves: ToneCurves): CurveTable? {
            if (curves.isIdentity) return null
            val master = curve(curves.master)
            fun channel(points: List<CurvePoint>): FloatArray {
                val spline = MonotoneSpline(points)
                return FloatArray(ENTRIES) { i -> spline.at(master[i]) }
            }
            return CurveTable(channel(curves.red), channel(curves.green), channel(curves.blue))
        }

        /** [points] as a table: a Fritsch–Carlson monotone cubic through them, clamped to 0..1. */
        fun curve(points: List<CurvePoint>): FloatArray {
            val spline = MonotoneSpline(points)
            return FloatArray(ENTRIES) { i -> spline.at(i / (ENTRIES - 1f)) }
        }

        private fun lookUp(table: FloatArray, value: Float): Float {
            val x = (if (value > 0f) minOf(value, 1f) else 0f) * (ENTRIES - 1)
            val i0 = minOf(floor(x).toInt(), ENTRIES - 2)
            val t = x - i0
            return table[i0] + (table[i0 + 1] - table[i0]) * t
        }
    }
}

/**
 * A piecewise cubic through the points that rises or falls only where they do (Fritsch–Carlson),
 * so a steep point never makes the curve overshoot.
 */
private class MonotoneSpline(points: List<CurvePoint>) {
    private val xs = FloatArray(points.size) { points[it].x }
    private val ys = FloatArray(points.size) { points[it].y }
    private val tangents = FloatArray(points.size)

    init {
        val n = points.size
        val secants = FloatArray(n - 1) { k -> (ys[k + 1] - ys[k]) / (xs[k + 1] - xs[k]) }
        tangents[0] = secants[0]
        tangents[n - 1] = secants[n - 2]
        for (k in 1 until n - 1) {
            tangents[k] = if (secants[k - 1] * secants[k] <= 0f) 0f else (secants[k - 1] + secants[k]) / 2f
        }
        for (k in 0 until n - 1) {
            if (secants[k] == 0f) {
                tangents[k] = 0f
                tangents[k + 1] = 0f
                continue
            }
            val alpha = tangents[k] / secants[k]
            val beta = tangents[k + 1] / secants[k]
            val length = alpha * alpha + beta * beta
            if (length > 9f) {
                val tau = 3f / sqrt(length)
                tangents[k] = tau * alpha * secants[k]
                tangents[k + 1] = tau * beta * secants[k]
            }
        }
    }

    fun at(x: Float): Float {
        val last = xs.size - 1
        if (x <= xs[0]) return ys[0].coerceIn(0f, 1f)
        if (x >= xs[last]) return ys[last].coerceIn(0f, 1f)
        var k = 0
        while (k < last - 1 && x >= xs[k + 1]) k++
        val h = xs[k + 1] - xs[k]
        val t = (x - xs[k]) / h
        val t2 = t * t
        val t3 = t2 * t
        val y = (2 * t3 - 3 * t2 + 1) * ys[k] +
            (t3 - 2 * t2 + t) * h * tangents[k] +
            (-2 * t3 + 3 * t2) * ys[k + 1] +
            (t3 - t2) * h * tangents[k + 1]
        return y.coerceIn(0f, 1f)
    }
}
