package com.frameflow.studio.core.media.photo

import android.graphics.Rect
import android.graphics.RectF
import com.frameflow.studio.core.media.gl.PixelSize
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.ImageLayer
import com.frameflow.studio.core.model.LayerPlacement
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** One size a photo can be saved at. */
data class PhotoSizeOption(val size: PixelSize, val kind: Kind) {
    enum class Kind {
        /** The cropped photo's own size. */
        ORIGINAL,

        /** The biggest this device can make, when the original is bigger than that. */
        LARGEST,

        /** A smaller size with this long side. */
        LONG_SIDE,
    }
}

/**
 * Where things land when a photo is turned, flipped, cropped and layered. Fractions have y
 * pointing down. The stored picture is the file's pixels before its EXIF turn; the frame is the
 * photo as shown after its turns, flips and crop.
 */
object PhotoGeometry {
    /** Pixels of picture kept around each tile, so filtering and sharpening see their neighbours. */
    const val TILE_MARGIN = 8

    private val LONG_SIDES = listOf(4096, 2048, 1080)

    /** Room for rounding when float fractions become whole pixels. */
    private const val EDGE = 1e-3

    /** Part of a region read in one piece: [inner] is drawn from it, [texture] (with margins) is decoded. */
    internal data class Tile(val inner: Rect, val texture: Rect)

    /** The frame's size in stored pixels, upright. */
    fun croppedSize(image: PhotoImage, transform: ClipTransform): PixelSize {
        val sideways = turns(image.rotationDegrees, transform) % 2 == 1
        val width = if (sideways) image.storedSize.height else image.storedSize.width
        val height = if (sideways) image.storedSize.width else image.storedSize.height
        val crop = transform.crop
        return PixelSize(
            max(1, (width * (crop.right - crop.left)).roundToInt()),
            max(1, (height * (crop.bottom - crop.top)).roundToInt()),
        )
    }

    /**
     * Where the frame's top-left, top-right, bottom-left and bottom-right corners read the stored
     * picture, as u, v pairs (v = 0 at the stored top), or relative to [region] of it.
     */
    fun sourceCorners(rotationDegrees: Int, transform: ClipTransform, region: RectF? = null): FloatArray {
        val out = FloatArray(8)
        for (i in 0 until 4) {
            val point = storedPoint(rotationDegrees, transform, CORNERS[2 * i], CORNERS[2 * i + 1])
            out[2 * i] = if (region == null) point[0] else (point[0] - region.left) / region.width()
            out[2 * i + 1] = if (region == null) point[1] else (point[1] - region.top) / region.height()
        }
        return out
    }

    /** The stored pixels the frame shows, rounded outwards. */
    fun cropRegion(image: PhotoImage, transform: ClipTransform): Rect {
        val corners = sourceCorners(image.rotationDegrees, transform)
        val us = floatArrayOf(corners[0], corners[2], corners[4], corners[6])
        val vs = floatArrayOf(corners[1], corners[3], corners[5], corners[7])
        val width = image.storedSize.width
        val height = image.storedSize.height
        val left = floor(us.min().toDouble() * width + EDGE).toInt().coerceIn(0, width - 1)
        val top = floor(vs.min().toDouble() * height + EDGE).toInt().coerceIn(0, height - 1)
        val right = ceil(us.max().toDouble() * width - EDGE).toInt().coerceIn(left + 1, width)
        val bottom = ceil(vs.max().toDouble() * height - EDGE).toInt().coerceIn(top + 1, height)
        return Rect(left, top, right, bottom)
    }

    /** The layer's corners (top-left, top-right, bottom-left, bottom-right) in NDC, y up. */
    fun layerCorners(layer: ImageLayer, frame: PixelSize, layerAspect: Float): FloatArray {
        val corners = layerFrameCorners(layer, frame, layerAspect)
        return FloatArray(8) { i -> if (i % 2 == 0) corners[i] * 2f - 1f else 1f - corners[i] * 2f }
    }

    /** Whether the frame point [x], [y] (fractions) is on the layer. */
    fun layerContains(layer: ImageLayer, frame: PixelSize, layerAspect: Float, x: Float, y: Float): Boolean {
        val width = layer.width * frame.width
        val height = width / layerAspect.coerceAtLeast(MIN_ASPECT)
        val dx = x * frame.width - layer.centerX * frame.width
        val dy = y * frame.height - layer.centerY * frame.height
        val angle = Math.toRadians(layer.rotationDegrees.toDouble())
        val localX = dx * cos(angle) + dy * sin(angle)
        val localY = -dx * sin(angle) + dy * cos(angle)
        return abs(localX) <= width / 2 && abs(localY) <= height / 2
    }

    /** The largest rectangle with [frame]'s shape centred in [box]. */
    fun fit(frame: PixelSize, box: PixelSize): RectF {
        val scale = min(box.width.toFloat() / frame.width, box.height.toFloat() / frame.height)
        val width = frame.width * scale
        val height = frame.height * scale
        val left = (box.width - width) / 2f
        val top = (box.height - height) / 2f
        return RectF(left, top, left + width, top + height)
    }

    /** The decoder's sample size that keeps the whole picture's long side within [maxSide]. */
    fun previewSampleSize(stored: PixelSize, maxSide: Int): Int {
        val long = max(stored.width, stored.height)
        val limit = max(1, maxSide)
        var sample = 1
        while ((long + sample - 1) / sample > limit) sample *= 2
        return sample
    }

    /** The largest sample size that still decodes [region] at least as big as [target], either way round. */
    fun regionSampleSize(region: Rect, target: PixelSize): Int {
        val regionLong = max(region.width(), region.height())
        val regionShort = min(region.width(), region.height())
        val targetLong = max(1, max(target.width, target.height))
        val targetShort = max(1, min(target.width, target.height))
        var sample = 1
        while (regionLong / (sample * 2) >= targetLong && regionShort / (sample * 2) >= targetShort) sample *= 2
        return sample
    }

    /**
     * The sizes a [cropped] photo can be saved at: its own size, or the largest that fits
     * [maxTexture], [maxPixels] and [maxSide]; then each smaller long side of 4096, 2048 and 1080.
     */
    fun exportSizes(cropped: PixelSize, maxTexture: Int, maxPixels: Long, maxSide: Int = Int.MAX_VALUE): List<PhotoSizeOption> {
        val limit = min(maxTexture, maxSide)
        val fits = cropped.width <= limit && cropped.height <= limit &&
            cropped.width.toLong() * cropped.height <= maxPixels
        val first = if (fits) {
            PhotoSizeOption(cropped, PhotoSizeOption.Kind.ORIGINAL)
        } else {
            PhotoSizeOption(largest(cropped, limit, maxPixels), PhotoSizeOption.Kind.LARGEST)
        }
        val firstLong = max(first.size.width, first.size.height)
        return listOf(first) + LONG_SIDES.filter { it < firstLong }.map { PhotoSizeOption(withLongSide(cropped, it), PhotoSizeOption.Kind.LONG_SIDE) }
    }

    /** [size] scaled so its long side is [long], keeping its shape. */
    internal fun withLongSide(size: PixelSize, long: Int): PixelSize =
        if (size.width >= size.height) {
            PixelSize(long, max(1, ((size.height.toLong() * long + size.width / 2) / size.width).toInt()))
        } else {
            PixelSize(max(1, ((size.width.toLong() * long + size.height / 2) / size.height).toInt()), long)
        }

    /**
     * [region] split into tiles that each decode, at [sample], within [maxSide] pixels a side
     * with [TILE_MARGIN] around them where the picture has room. Edges stay on the sample grid.
     */
    internal fun tiles(region: Rect, image: PixelSize, sample: Int, maxSide: Int): List<Tile> {
        val step = max(1, maxSide - 2 * TILE_MARGIN - 1) * sample
        val xs = cuts(region.left, region.right, step)
        val ys = cuts(region.top, region.bottom, step)
        return buildList {
            for (row in 0 until ys.size - 1) for (column in 0 until xs.size - 1) {
                val inner = Rect(xs[column], ys[row], xs[column + 1], ys[row + 1])
                add(Tile(inner, textureFor(inner, image, sample)))
            }
        }
    }

    /** Where the frame fraction [x], [y] reads the stored picture, as u, v fractions. */
    internal fun storedPoint(rotationDegrees: Int, transform: ClipTransform, x: Float, y: Float): FloatArray {
        val crop = transform.crop
        var dx = crop.left + x * (crop.right - crop.left)
        var dy = crop.top + y * (crop.bottom - crop.top)
        if (transform.flipHorizontal) dx = 1f - dx
        if (transform.flipVertical) dy = 1f - dy
        return when (turns(rotationDegrees, transform)) {
            1 -> floatArrayOf(dy, 1f - dx)
            2 -> floatArrayOf(1f - dx, 1f - dy)
            3 -> floatArrayOf(1f - dy, dx)
            else -> floatArrayOf(dx, dy)
        }
    }

    /** Where the stored fraction [u], [v] shows in the frame, as fractions (outside 0..1 when cropped away). */
    internal fun framePoint(rotationDegrees: Int, transform: ClipTransform, u: Float, v: Float): FloatArray {
        var (dx, dy) = when (turns(rotationDegrees, transform)) {
            1 -> 1f - v to u
            2 -> 1f - u to 1f - v
            3 -> v to 1f - u
            else -> u to v
        }
        if (transform.flipHorizontal) dx = 1f - dx
        if (transform.flipVertical) dy = 1f - dy
        val crop = transform.crop
        return floatArrayOf((dx - crop.left) / (crop.right - crop.left), (dy - crop.top) / (crop.bottom - crop.top))
    }

    /** The layer's corners (top-left, top-right, bottom-left, bottom-right) as frame fractions. */
    internal fun layerFrameCorners(layer: ImageLayer, frame: PixelSize, layerAspect: Float): FloatArray {
        val width = layer.width * frame.width
        return boxCorners(layer.centerX, layer.centerY, width, width / layerAspect.coerceAtLeast(MIN_ASPECT), layer.rotationDegrees, frame)
    }

    /**
     * A drawn text's corners, in the same order, as frame fractions: a [bitmapWidth]×[bitmapHeight]
     * drawing made for [frame] at [drawnScale] shows at [placement]'s scale, centred there and
     * turned clockwise by its degrees.
     */
    internal fun textFrameCorners(placement: LayerPlacement, frame: PixelSize, bitmapWidth: Int, bitmapHeight: Int, drawnScale: Float): FloatArray {
        val grow = placement.scale / drawnScale
        return boxCorners(placement.centerX, placement.centerY, bitmapWidth * grow, bitmapHeight * grow, placement.rotationDegrees, frame)
    }

    /**
     * A border's bands (top, bottom, left, right) as frame fractions: each [width] of the frame's
     * shorter side wide, inside its edges. None at no width.
     */
    internal fun borderBands(width: Float, frame: PixelSize): List<RectF> {
        if (!(width > 0f)) return emptyList()
        val band = width * min(frame.width, frame.height)
        val x = (band / frame.width).coerceAtMost(0.5f)
        val y = (band / frame.height).coerceAtMost(0.5f)
        return listOf(RectF(0f, 0f, 1f, y), RectF(0f, 1f - y, 1f, 1f), RectF(0f, y, x, 1f - y), RectF(1f - x, y, 1f, 1f - y))
    }

    /** The corners of a [width]×[height] pixel box centred at frame fractions, turned clockwise by [rotationDegrees]. */
    private fun boxCorners(centerXFraction: Float, centerYFraction: Float, width: Float, height: Float, rotationDegrees: Float, frame: PixelSize): FloatArray {
        val centerX = centerXFraction * frame.width
        val centerY = centerYFraction * frame.height
        val angle = Math.toRadians(rotationDegrees.toDouble())
        val cos = cos(angle).toFloat()
        val sin = sin(angle).toFloat()
        val out = FloatArray(8)
        for (i in 0 until 4) {
            val dx = (CORNERS[2 * i] - 0.5f) * width
            val dy = (CORNERS[2 * i + 1] - 0.5f) * height
            out[2 * i] = (centerX + dx * cos - dy * sin) / frame.width
            out[2 * i + 1] = (centerY + dx * sin + dy * cos) / frame.height
        }
        return out
    }

    /** Width over height of [image] upright. */
    internal fun uprightAspect(image: PhotoImage): Float {
        val sideways = quarterTurns(image.rotationDegrees) % 2 == 1
        val size = image.storedSize
        return if (sideways) size.height.toFloat() / size.width else size.width.toFloat() / size.height
    }

    private fun largest(size: PixelSize, maxTexture: Int, maxPixels: Long): PixelSize {
        val long = max(size.width, size.height)
        var targetLong = min(long, maxTexture)
        val areaScale = sqrt(maxPixels.toDouble() / (size.width.toDouble() * size.height))
        if (areaScale < 1.0) targetLong = min(targetLong, floor(long * areaScale).toInt())
        targetLong = max(1, targetLong)
        var result = withLongSide(size, targetLong)
        while (result.width.toLong() * result.height > maxPixels && targetLong > 1) {
            targetLong--
            result = withLongSide(size, targetLong)
        }
        return result
    }

    private fun cuts(start: Int, end: Int, step: Int): List<Int> = buildList {
        var at = start
        while (at < end) {
            add(at)
            at += step
        }
        add(end)
    }

    private fun textureFor(inner: Rect, image: PixelSize, sample: Int): Rect {
        val left = inner.left - sample * min(TILE_MARGIN, inner.left / sample)
        val top = inner.top - sample * min(TILE_MARGIN, inner.top / sample)
        val right = min(image.width, left + ceilDiv(inner.right + sample * TILE_MARGIN - left, sample) * sample)
        val bottom = min(image.height, top + ceilDiv(inner.bottom + sample * TILE_MARGIN - top, sample) * sample)
        return Rect(left, top, right, bottom)
    }

    private fun ceilDiv(value: Int, by: Int): Int = (value + by - 1) / by

    private fun quarterTurns(degrees: Int): Int = Math.floorMod((degrees / 90f).roundToInt(), 4)

    private fun turns(rotationDegrees: Int, transform: ClipTransform): Int =
        (quarterTurns(rotationDegrees) + quarterTurns(transform.rotationDegrees)) % 4

    /** Top-left, top-right, bottom-left, bottom-right. */
    private val CORNERS = floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f)

    private const val MIN_ASPECT = 1e-3f
}
