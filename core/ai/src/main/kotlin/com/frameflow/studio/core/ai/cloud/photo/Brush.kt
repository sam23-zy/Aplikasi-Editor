package com.frameflow.studio.core.ai.cloud.photo

import java.util.Arrays
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** A point of a brush stroke, as fractions of the upright photo's width and height. */
data class BrushPoint(val x: Float, val y: Float)

/**
 * One stroke of the erase brush: its [points] in order, its [radius] as a fraction of the upright
 * photo's long side, and whether it is the eraser, which takes the brush off again.
 */
data class BrushStroke(val points: List<BrushPoint>, val radius: Float, val erase: Boolean)

/** A rectangle of pixels; [right] and [bottom] are exclusive. */
data class PixelRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

/**
 * Brush strokes as an 8-bit mask, 255 where brushed. A stroke paints discs of `radius × long side`
 * pixels along its path, at most half a radius (and at most a pixel when that is less) apart; a
 * pixel is in a disc when its whole-pixel position is within the radius of the disc's centre.
 */
object BrushMask {
    private const val BRUSHED: Byte = -1 // 255

    /** The mask of [strokes] over a [width] × [height] picture, row by row; later strokes win. */
    fun render(strokes: List<BrushStroke>, width: Int, height: Int): ByteArray {
        require(width > 0 && height > 0) { "Empty picture: $width × $height" }
        val mask = ByteArray(width * height)
        for (stroke in strokes) {
            val r = radiusOf(stroke, width, height)
            if (stroke.points.isEmpty() || r <= 0.0) continue
            val value: Byte = if (stroke.erase) 0 else BRUSHED
            centres(stroke, width, height, r) { cx, cy -> disc(mask, width, height, cx, cy, r, value) }
        }
        return mask
    }

    /** The smallest rectangle holding every brushed pixel of [mask]; null when nothing is brushed. */
    fun bounds(mask: ByteArray, width: Int, height: Int): PixelRect? {
        require(mask.size == width * height) { "${mask.size} values for $width × $height" }
        var left = width
        var top = height
        var right = -1
        var bottom = -1
        for (y in 0 until height) {
            val row = y * width
            var first = -1
            for (x in 0 until width) if (mask[row + x] != 0.toByte()) { first = x; break }
            if (first < 0) continue
            var last = first
            for (x in width - 1 downTo first) if (mask[row + x] != 0.toByte()) { last = x; break }
            left = min(left, first)
            right = max(right, last)
            if (top == height) top = y
            bottom = y
        }
        return if (right < 0) null else PixelRect(left, top, right + 1, bottom + 1)
    }

    /**
     * The rectangle the brush (not the eraser) can reach, from the strokes' geometry alone: no
     * smaller than what [render] brushes, and null when no brush stroke touches the picture.
     */
    fun boundsOf(strokes: List<BrushStroke>, width: Int, height: Int): PixelRect? {
        var left = Int.MAX_VALUE
        var top = Int.MAX_VALUE
        var right = Int.MIN_VALUE
        var bottom = Int.MIN_VALUE
        for (stroke in strokes) {
            val r = radiusOf(stroke, width, height)
            if (stroke.erase || stroke.points.isEmpty() || r <= 0.0) continue
            // A stroke's discs all lie within the box of its points' discs.
            var x0 = Double.MAX_VALUE
            var y0 = Double.MAX_VALUE
            var x1 = -Double.MAX_VALUE
            var y1 = -Double.MAX_VALUE
            for (point in stroke.points) {
                val cx = centreX(point, width)
                val cy = centreY(point, height)
                x0 = min(x0, cx - r)
                y0 = min(y0, cy - r)
                x1 = max(x1, cx + r)
                y1 = max(y1, cy + r)
            }
            val l = max(0.0, ceil(x0)).toInt()
            val t = max(0.0, ceil(y0)).toInt()
            val rr = min(width - 1.0, floor(x1)).toInt()
            val b = min(height - 1.0, floor(y1)).toInt()
            if (l > rr || t > b) continue
            left = min(left, l)
            top = min(top, t)
            right = max(right, rr)
            bottom = max(bottom, b)
        }
        return if (right < left) null else PixelRect(left, top, right + 1, bottom + 1)
    }

    private fun radiusOf(stroke: BrushStroke, width: Int, height: Int): Double = (stroke.radius * max(width, height)).toDouble()

    private fun centreX(point: BrushPoint, width: Int): Double = (point.x * width).toDouble()

    private fun centreY(point: BrushPoint, height: Int): Double = (point.y * height).toDouble()

    /** Calls [paint] with each disc centre along [stroke]: its points, and between them no more than a step apart. */
    private inline fun centres(stroke: BrushStroke, width: Int, height: Int, r: Double, paint: (Double, Double) -> Unit) {
        val step = max(1.0, r / 2)
        var px = centreX(stroke.points[0], width)
        var py = centreY(stroke.points[0], height)
        paint(px, py)
        for (i in 1 until stroke.points.size) {
            val nx = centreX(stroke.points[i], width)
            val ny = centreY(stroke.points[i], height)
            val n = max(1, ceil(hypot(nx - px, ny - py) / step).toInt())
            for (k in 1..n) paint(px + (nx - px) * k / n, py + (ny - py) * k / n)
            px = nx
            py = ny
        }
    }

    private fun disc(mask: ByteArray, width: Int, height: Int, cx: Double, cy: Double, r: Double, value: Byte) {
        val r2 = r * r
        val top = max(0, ceil(cy - r).toInt() - 1)
        val bottom = min(height - 1, floor(cy + r).toInt() + 1)
        for (y in top..bottom) {
            val dy = y - cy
            val room = r2 - dy * dy
            if (room < 0) continue
            val half = sqrt(room)
            var x0 = ceil(cx - half).toInt()
            var x1 = floor(cx + half).toInt()
            while (inside(x0 - 1, cx, room)) x0--
            while (x0 <= x1 && !inside(x0, cx, room)) x0++
            while (inside(x1 + 1, cx, room)) x1++
            while (x1 >= x0 && !inside(x1, cx, room)) x1--
            x0 = max(x0, 0)
            x1 = min(x1, width - 1)
            if (x0 <= x1) Arrays.fill(mask, y * width + x0, y * width + x1 + 1, value)
        }
    }

    private fun inside(x: Int, cx: Double, room: Double): Boolean {
        val dx = x - cx
        return dx * dx <= room
    }
}
