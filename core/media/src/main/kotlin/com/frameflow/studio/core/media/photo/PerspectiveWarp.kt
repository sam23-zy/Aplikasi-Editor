package com.frameflow.studio.core.media.photo

import com.frameflow.studio.core.model.Perspective
import kotlin.math.max

/**
 * The projective warp of a photo's Perspective: the frame shows a four-sided part of the cropped
 * picture, stretched to fill it. Points are fractions of the cropped picture with y down.
 */
object PerspectiveWarp {
    /** How far each end of a narrowed edge moves in, at an amount of 1. */
    const val MAX_INSET = 0.15f

    /**
     * The part of the cropped picture the frame shows, as fractions (TL, TR, BL, BR as x, y
     * pairs). Each edge narrows by 0.15·|amount| at each end:
     * - vertical > 0 narrows the top edge, and < 0 the bottom;
     * - horizontal > 0 narrows the right edge, and < 0 the left.
     * With a = 0.15·max(v, 0), b = 0.15·max(−v, 0), c = 0.15·max(h, 0), d = 0.15·max(−h, 0):
     * TL = (a, d), TR = (1 − a, c), BL = (b, 1 − d), BR = (1 − b, 1 − c).
     * Every corner lies in the picture, so no corner of the frame is empty.
     */
    fun sourceQuad(perspective: Perspective): FloatArray {
        val v = perspective.vertical.coerceIn(-1f, 1f)
        val h = perspective.horizontal.coerceIn(-1f, 1f)
        val a = MAX_INSET * max(v, 0f)
        val b = MAX_INSET * max(-v, 0f)
        val c = MAX_INSET * max(h, 0f)
        val d = MAX_INSET * max(-h, 0f)
        return floatArrayOf(a, d, 1f - a, c, b, 1f - d, 1f - b, 1f - c)
    }

    /**
     * The row-major 3×3 homography taking the unit square's corners (TL, TR, BL, BR) to [quad]'s:
     * a point (u, v) goes to ((h0·u + h1·v + h2) / w, (h3·u + h4·v + h5) / w) with
     * w = h6·u + h7·v + h8.
     */
    fun squareToQuad(quad: FloatArray): FloatArray {
        require(quad.size == 8) { "A quad has four corners" }
        // Heckbert's square-to-quad mapping, with the corners taken round the square: TL, TR, BR, BL.
        val x0 = quad[0].toDouble()
        val y0 = quad[1].toDouble()
        val x1 = quad[2].toDouble()
        val y1 = quad[3].toDouble()
        val x2 = quad[6].toDouble()
        val y2 = quad[7].toDouble()
        val x3 = quad[4].toDouble()
        val y3 = quad[5].toDouble()
        val dx1 = x1 - x2
        val dx2 = x3 - x2
        val dx3 = x0 - x1 + x2 - x3
        val dy1 = y1 - y2
        val dy2 = y3 - y2
        val dy3 = y0 - y1 + y2 - y3
        val det = dx1 * dy2 - dx2 * dy1
        val g = (dx3 * dy2 - dx2 * dy3) / det
        val h = (dx1 * dy3 - dx3 * dy1) / det
        return floatArrayOf(
            (x1 - x0 + g * x1).toFloat(), (x3 - x0 + h * x3).toFloat(), x0.toFloat(),
            (y1 - y0 + g * y1).toFloat(), (y3 - y0 + h * y3).toFloat(), y0.toFloat(),
            g.toFloat(), h.toFloat(), 1f,
        )
    }

    /** Where [homography] takes the point ([x], [y]). */
    fun map(homography: FloatArray, x: Float, y: Float): FloatArray {
        val w = homography[6] * x + homography[7] * y + homography[8]
        return floatArrayOf(
            (homography[0] * x + homography[1] * y + homography[2]) / w,
            (homography[3] * x + homography[4] * y + homography[5]) / w,
        )
    }
}
