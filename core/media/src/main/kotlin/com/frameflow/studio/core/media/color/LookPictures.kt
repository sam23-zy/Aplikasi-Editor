package com.frameflow.studio.core.media.color

import android.content.Context
import android.graphics.Bitmap
import androidx.core.net.toUri
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.media.gl.PixelSize
import com.frameflow.studio.core.media.photo.PhotoDecoder
import com.frameflow.studio.core.media.photo.PhotoGeometry
import com.frameflow.studio.core.media.photo.PhotoImage
import com.frameflow.studio.core.media.thumbnail.MediaBitmaps
import com.frameflow.studio.core.model.ClipTransform
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** The small, uncoloured pictures the Filters panel shows each look on. */
interface LookPictureSource {
    /**
     * [image] as its frame shows it (upright, then turned, flipped and cropped by [transform]),
     * at most [maxPx] on its long side and never enlarged; null when it cannot be read.
     */
    suspend fun photo(image: PhotoImage, transform: ClipTransform, maxPx: Int): Bitmap?

    /** The key frame of the video at [uri] nearest [atUs], shown as [photo] shows a picture; null when it cannot be read. */
    suspend fun videoFrame(uri: String, atUs: Long, transform: ClipTransform, maxPx: Int): Bitmap?
}

class MediaLookPictures @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : LookPictureSource {

    override suspend fun photo(image: PhotoImage, transform: ClipTransform, maxPx: Int): Bitmap? = withContext(io) {
        framedPhoto(context, image, transform, maxPx)
    }

    override suspend fun videoFrame(uri: String, atUs: Long, transform: ClipTransform, maxPx: Int): Bitmap? = withContext(io) {
        val frame = MediaBitmaps.videoFrame(context, uri.toUri(), atUs, decodeSide(transform, maxPx)) ?: return@withContext null
        framedFrame(frame, uri, transform, maxPx)
    }
}

/** The most a whole picture is decoded at, so that a small crop cannot ask for a large bitmap. */
private const val MAX_DECODE_SIDE = 512

/** The long side a whole picture needs for its crop to come out [maxPx] across. */
internal fun decodeSide(transform: ClipTransform, maxPx: Int): Int {
    val crop = transform.crop
    val kept = min(crop.right - crop.left, crop.bottom - crop.top).coerceIn(1e-3f, 1f)
    return ceil(maxPx / kept).toInt().coerceIn(1, max(maxPx, MAX_DECODE_SIDE))
}

/** [image] decoded no larger than it needs to be and [framed]; null when it cannot be read. */
internal fun framedPhoto(context: Context, image: PhotoImage, transform: ClipTransform, maxPx: Int): Bitmap? {
    val stored = image.storedSize
    if (stored.width <= 0 || stored.height <= 0) return null
    val sample = MediaBitmaps.sampleSizeFor(stored.width, stored.height, decodeSide(transform, maxPx))
    val decoded = PhotoDecoder(context).decode(image.uri, sample) ?: return null
    return try {
        framed(decoded, image.rotationDegrees, transform, PhotoGeometry.croppedSize(image, transform), maxPx)
    } finally {
        decoded.recycle()
    }
}

/** An upright video [frame] of [uri], [framed]; the frame is recycled. */
internal fun framedFrame(frame: Bitmap, uri: String, transform: ClipTransform, maxPx: Int): Bitmap = try {
    val upright = PhotoImage(uri, rotationDegrees = 0, storedSize = PixelSize(frame.width, frame.height))
    framed(frame, rotationDegrees = 0, transform, PhotoGeometry.croppedSize(upright, transform), maxPx)
} finally {
    frame.recycle()
}

/**
 * [source] (a picture as stored, which [rotationDegrees] turns upright) as a frame of [frame]'s
 * shape shows it, through [transform], fitted into [maxPx] without being enlarged. Each pixel
 * reads the source where the renderers would, blended between its four nearest pixels.
 */
internal fun framed(source: Bitmap, rotationDegrees: Int, transform: ClipTransform, frame: PixelSize, maxPx: Int): Bitmap {
    val scale = min(1f, maxPx.toFloat() / max(frame.width, frame.height))
    val width = max(1, (frame.width * scale).roundToInt())
    val height = max(1, (frame.height * scale).roundToInt())
    val sourceWidth = source.width
    val sourceHeight = source.height
    val pixels = IntArray(sourceWidth * sourceHeight)
    source.getPixels(pixels, 0, sourceWidth, 0, 0, sourceWidth, sourceHeight)
    val out = IntArray(width * height)
    for (y in 0 until height) {
        for (x in 0 until width) {
            val point = PhotoGeometry.storedPoint(rotationDegrees, transform, (x + 0.5f) / width, (y + 0.5f) / height)
            out[y * width + x] = bilinear(pixels, sourceWidth, sourceHeight, point[0] * sourceWidth - 0.5f, point[1] * sourceHeight - 0.5f)
        }
    }
    return Bitmap.createBitmap(out, width, height, Bitmap.Config.ARGB_8888)
}

private fun bilinear(pixels: IntArray, width: Int, height: Int, x: Float, y: Float): Int {
    val x0 = floor(x).toInt()
    val y0 = floor(y).toInt()
    val fx = x - x0
    val fy = y - y0
    fun at(px: Int, py: Int) = pixels[py.coerceIn(0, height - 1) * width + px.coerceIn(0, width - 1)]
    val a = at(x0, y0)
    val b = at(x0 + 1, y0)
    val c = at(x0, y0 + 1)
    val d = at(x0 + 1, y0 + 1)
    var result = 0
    for (shift in intArrayOf(24, 16, 8, 0)) {
        fun channel(color: Int) = (color ushr shift) and 0xFF
        val top = channel(a) + (channel(b) - channel(a)) * fx
        val bottom = channel(c) + (channel(d) - channel(c)) * fx
        val value = (top + (bottom - top) * fy).roundToInt().coerceIn(0, 255)
        result = result or (value shl shift)
    }
    return result
}
