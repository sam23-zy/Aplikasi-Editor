package com.frameflow.studio.feature.editor.color

import com.frameflow.studio.core.model.CurvePoint
import com.frameflow.studio.core.model.ToneCurves

/**
 * Editing a tone curve's points, in curve units (x and y 0..1, y up). Every result stays a valid
 * curve: the ends at x = 0 and x = 1, x strictly increasing, at most [ToneCurves.MAX_POINTS].
 */
object CurveGeometry {
    /** Points closer together than this along x would make an unusable, near-vertical curve. */
    const val MIN_GAP = 0.02f

    /** How far beyond the top or bottom an inner point is dragged to take it away. */
    const val REMOVE_DISTANCE = 0.15f

    /** [points] with a new point at ([x], [y]); null when it is too near another point, or the curve is full. */
    fun add(points: List<CurvePoint>, x: Float, y: Float): List<CurvePoint>? {
        if (points.size >= ToneCurves.MAX_POINTS || !x.isFinite() || !y.isFinite()) return null
        if (points.any { kotlin.math.abs(it.x - x) < MIN_GAP }) return null
        if (x <= 0f || x >= 1f) return null
        val index = points.indexOfFirst { it.x > x }.takeIf { it > 0 } ?: return null
        return points.toMutableList().apply { add(index, CurvePoint(x, y.coerceIn(0f, 1f))) }
    }

    /**
     * [points] with point [index] moved to ([x], [y]): y kept within 0..1, x strictly between its
     * neighbours (by [MIN_GAP] when there is room), and the end points only up and down.
     */
    fun move(points: List<CurvePoint>, index: Int, x: Float, y: Float): List<CurvePoint> {
        if (index !in points.indices || !x.isFinite() || !y.isFinite()) return points
        val newY = y.coerceIn(0f, 1f)
        val newX = when (index) {
            0 -> 0f
            points.lastIndex -> 1f
            else -> {
                val low = points[index - 1].x
                val high = points[index + 1].x
                val gap = minOf(MIN_GAP, (high - low) / 3f)
                x.coerceIn(low + gap, high - gap)
            }
        }
        return points.toMutableList().apply { set(index, CurvePoint(newX, newY)) }
    }

    /** True when a point dragged to [dragY] (unclamped) is far enough off the curve's box to go. */
    fun shouldRemove(dragY: Float): Boolean = dragY > 1f + REMOVE_DISTANCE || dragY < -REMOVE_DISTANCE

    /** [points] without inner point [index]; the end points stay. */
    fun remove(points: List<CurvePoint>, index: Int): List<CurvePoint> {
        if (index <= 0 || index >= points.lastIndex) return points
        return points.filterIndexed { i, _ -> i != index }
    }
}
