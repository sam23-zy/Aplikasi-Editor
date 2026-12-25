package com.frameflow.studio.core.media.photo

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.core.graphics.createBitmap
import com.frameflow.studio.core.media.gl.PixelSize
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.FacePoint
import com.frameflow.studio.core.model.FaceShape
import com.frameflow.studio.core.model.PhotoRetouch
import com.frameflow.studio.core.model.shownPoint
import java.nio.ByteBuffer
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Where a retouch works, for one framing of the photo: a picture at the frame's shape, its long
 * side at most [MAX_SIDE], whose red is the skin (each face's oval without its eyes, brows and
 * lips, feathered by a blur reaching 3% of the face's width), green the eyes and blue the inner
 * mouth (each feathered by 1%). Faces are found on the upright photo, and their points go
 * through the photo's turns, flips and crop as the picture does. Where faces overlap, the larger
 * value is kept.
 */
object RetouchMasks {
    const val MAX_SIDE = 1024

    /** How far the skin's feather reaches, as a share of the face's width. */
    private const val SKIN_FEATHER = 0.03f

    /** How far the eyes' and the mouth's feathers reach, as a share of the face's width. */
    private const val FEATURE_FEATHER = 0.01f

    /** The size of the masks for a frame of [frame] pixels: the frame's, with its long side at most [MAX_SIDE]. */
    fun sizeFor(frame: PixelSize): PixelSize =
        if (max(frame.width, frame.height) <= MAX_SIDE) frame else PhotoGeometry.withLongSide(frame, MAX_SIDE)

    /**
     * The width of the largest face as the frame shows it, in pixels of masks of [size]: the
     * shorter side of its oval's box, which is its width however the photo is turned.
     */
    fun largestFaceWidth(retouch: PhotoRetouch, transform: ClipTransform, size: PixelSize): Float =
        retouch.faces.maxOfOrNull { faceWidth(shown(it.oval, transform, size)) } ?: 0f

    /** The masks of [retouch]'s faces for a frame of [frame] pixels showing the photo through [transform]. */
    fun draw(retouch: PhotoRetouch, transform: ClipTransform, frame: PixelSize): Bitmap {
        val size = sizeFor(frame)
        val skin = ByteArray(size.width * size.height)
        val eyes = ByteArray(size.width * size.height)
        val mouth = ByteArray(size.width * size.height)
        for (face in retouch.faces) drawFace(face, transform, size, skin, eyes, mouth)
        val pixels = IntArray(size.width * size.height) { i ->
            (0xFF shl 24) or ((skin[i].toInt() and 0xFF) shl 16) or ((eyes[i].toInt() and 0xFF) shl 8) or (mouth[i].toInt() and 0xFF)
        }
        return createBitmap(size.width, size.height).apply { setPixels(pixels, 0, size.width, 0, 0, size.width, size.height) }
    }

    private fun drawFace(face: FaceShape, transform: ClipTransform, size: PixelSize, skin: ByteArray, eyes: ByteArray, mouth: ByteArray) {
        val oval = shown(face.oval, transform, size)
        val width = faceWidth(oval)
        if (width <= 0f) return
        val skinSigma = SKIN_FEATHER * width / 2f
        val featureSigma = FEATURE_FEATHER * width / 2f
        // The part of the masks this face can reach: its oval's box and its feather's reach.
        val reach = ceil(3f * skinSigma).toInt() + 2
        val left = max(0, floor(oval.minOf(0)).toInt() - reach)
        val top = max(0, floor(oval.minOf(1)).toInt() - reach)
        val right = min(size.width, ceil(oval.maxOf(0)).toInt() + reach)
        val bottom = min(size.height, ceil(oval.maxOf(1)).toInt() + reach)
        if (right <= left || bottom <= top) return
        val area = createBitmap(right - left, bottom - top, Bitmap.Config.ALPHA_8)
        try {
            val canvas = Canvas(area)
            canvas.translate(-left.toFloat(), -top.toFloat())
            val cuts = listOf(face.leftEye, face.rightEye, face.leftBrow, face.rightBrow, face.outerLips)
            fill(canvas, listOf(oval), cuts.map { shown(it, transform, size) })
            merge(area, left, top, skinSigma, skin, size)
            area.eraseColor(0)
            fill(canvas, listOf(face.leftEye, face.rightEye).map { shown(it, transform, size) })
            merge(area, left, top, featureSigma, eyes, size)
            area.eraseColor(0)
            fill(canvas, listOf(shown(face.innerMouth, transform, size)))
            merge(area, left, top, featureSigma, mouth, size)
        } finally {
            area.recycle()
        }
    }

    /** Fills [shapes] and then clears [cuts] out of them, with smooth edges. */
    private fun fill(canvas: Canvas, shapes: List<FloatArray>, cuts: List<FloatArray> = emptyList()) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        for (shape in shapes) canvas.drawPath(pathOf(shape), paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        for (cut in cuts) canvas.drawPath(pathOf(cut), paint)
    }

    /** Blurs the 8-bit [area] (placed at [left], [top] of the masks) by [sigma] and keeps the larger value in [channel]. */
    private fun merge(area: Bitmap, left: Int, top: Int, sigma: Float, channel: ByteArray, size: PixelSize) {
        val width = area.width
        val height = area.height
        val stride = area.rowBytes
        val bytes = ByteBuffer.allocate(stride * height).also { area.copyPixelsToBuffer(it) }.array()
        val values = FloatArray(width * height) { i -> (bytes[(i / width) * stride + i % width].toInt() and 0xFF).toFloat() }
        gaussian(values, width, height, sigma)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val value = values[y * width + x].roundToInt().coerceIn(0, 255)
                val index = (top + y) * size.width + left + x
                if (value > (channel[index].toInt() and 0xFF)) channel[index] = value.toByte()
            }
        }
    }

    /** A Gaussian blur of [sigma] pixels, as three box blurs across and down, the edges held. */
    private fun gaussian(values: FloatArray, width: Int, height: Int, sigma: Float) {
        val scratch = FloatArray(values.size)
        for (box in boxesFor(sigma)) {
            val radius = (box - 1) / 2
            if (radius == 0) continue
            boxAcross(values, scratch, width, height, radius)
            boxDown(scratch, values, width, height, radius)
        }
    }

    /** The widths of three box blurs that together blur like a Gaussian of [sigma]. */
    private fun boxesFor(sigma: Float): IntArray {
        val ideal = sqrt(12.0 * sigma * sigma / 3 + 1)
        var low = floor(ideal).toInt()
        if (low % 2 == 0) low--
        val high = low + 2
        val lows = ((12.0 * sigma * sigma - 3 * low * low - 12 * low - 9) / (-4.0 * low - 4)).roundToInt()
        return IntArray(3) { if (it < lows) low else high }
    }

    private fun boxAcross(from: FloatArray, to: FloatArray, width: Int, height: Int, radius: Int) {
        val scale = 1f / (2 * radius + 1)
        for (y in 0 until height) {
            val row = y * width
            var sum = 0f
            for (k in -radius..radius) sum += from[row + k.coerceIn(0, width - 1)]
            for (x in 0 until width) {
                to[row + x] = sum * scale
                sum += from[row + min(x + radius + 1, width - 1)] - from[row + max(x - radius, 0)]
            }
        }
    }

    private fun boxDown(from: FloatArray, to: FloatArray, width: Int, height: Int, radius: Int) {
        val scale = 1f / (2 * radius + 1)
        for (x in 0 until width) {
            var sum = 0f
            for (k in -radius..radius) sum += from[k.coerceIn(0, height - 1) * width + x]
            for (y in 0 until height) {
                to[y * width + x] = sum * scale
                sum += from[min(y + radius + 1, height - 1) * width + x] - from[max(y - radius, 0) * width + x]
            }
        }
    }

    /** [polygon]'s points as the frame shows them, in pixels of masks of [size], as x, y pairs. */
    private fun shown(polygon: List<FacePoint>, transform: ClipTransform, size: PixelSize): FloatArray {
        val points = FloatArray(polygon.size * 2)
        polygon.forEachIndexed { i, point ->
            val shown = transform.shownPoint(point.x, point.y)
            points[2 * i] = shown[0] * size.width
            points[2 * i + 1] = shown[1] * size.height
        }
        return points
    }

    private fun faceWidth(oval: FloatArray): Float = min(oval.maxOf(0) - oval.minOf(0), oval.maxOf(1) - oval.minOf(1))

    /** The smallest x ([axis] 0) or y ([axis] 1) of the x, y pairs. */
    private fun FloatArray.minOf(axis: Int): Float = (axis until size step 2).minOf { this[it] }

    private fun FloatArray.maxOf(axis: Int): Float = (axis until size step 2).maxOf { this[it] }

    private fun pathOf(points: FloatArray) = Path().apply {
        moveTo(points[0], points[1])
        for (i in 2 until points.size step 2) lineTo(points[i], points[i + 1])
        close()
    }
}
