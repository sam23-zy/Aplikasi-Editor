package com.frameflow.studio.core.media.thumbnail

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import java.io.IOException
import kotlin.math.ceil

/** Small, upright bitmaps of photos and video frames, decoded without loading the full image. */
internal object MediaBitmaps {

    /** The photo at [uri], sampled down to fit a [maxSizePx] square and turned upright. */
    fun photo(context: Context, uri: Uri, maxSizePx: Int, rotationDegrees: Int): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        try {
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        } catch (_: Exception) {
            return null
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight, maxSizePx)
        }
        val decoded = try {
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        } catch (_: Exception) {
            null
        } ?: return null
        return fitAndRotate(decoded, maxSizePx, rotationDegrees)
    }

    /** The EXIF rotation of the photo at [uri], or 0 when it has none or cannot be read. */
    fun photoRotation(context: Context, uri: Uri): Int = try {
        context.contentResolver.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees } ?: 0
    } catch (_: IOException) {
        0
    }

    /** The video frame nearest [atUs] (on a key frame), fitted into a [maxSizePx] square. */
    fun videoFrame(context: Context, uri: Uri, atUs: Long, maxSizePx: Int): Bitmap? =
        withRetriever(context, uri) { retriever -> retriever.frameFitting(atUs, maxSizePx) }

    /**
     * The video frame shown at [atUs] (decoded on from the key frame before it, so slower than
     * [videoFrame]), upright and fitted into a [maxSizePx] square.
     */
    fun exactVideoFrame(context: Context, uri: Uri, atUs: Long, maxSizePx: Int): Bitmap? =
        withRetriever(context, uri) { retriever -> retriever.frameFitting(atUs, maxSizePx, MediaMetadataRetriever.OPTION_CLOSEST) }

    /**
     * The video frame nearest [atUs] (on a key frame), upright and just large enough to cover a
     * [widthPx]×[heightPx] box, for views that crop it to fill the box.
     */
    fun videoFrameCovering(context: Context, uri: Uri, atUs: Long, widthPx: Int, heightPx: Int): Bitmap? =
        withRetriever(context, uri) { retriever -> videoFrameCovering(retriever, atUs, widthPx, heightPx) }

    /**
     * As [videoFrameCovering], from a [retriever] already open on the video. A failing retriever
     * throws rather than giving null, so that whoever keeps it open can let it go.
     */
    fun videoFrameCovering(retriever: MediaMetadataRetriever, atUs: Long, widthPx: Int, heightPx: Int): Bitmap? {
        fun key(key: Int) = retriever.extractMetadata(key)?.toIntOrNull() ?: 0
        val width = key(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
        val height = key(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
        val quarterTurned = key(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180 != 0
        val longSide = if (quarterTurned) {
            coverLongSide(height, width, widthPx, heightPx)
        } else {
            coverLongSide(width, height, widthPx, heightPx)
        }
        return retriever.frameFitting(atUs, longSide)
    }

    /**
     * The long side of a [frameWidth]×[frameHeight] picture scaled to just cover a [boxWidth]×
     * [boxHeight] box, never enlarged. Fitting a frame into a square of this side gives exactly
     * that size, whichever way the frame is turned. Unknown sizes give the box's long side.
     */
    fun coverLongSide(frameWidth: Int, frameHeight: Int, boxWidth: Int, boxHeight: Int): Int {
        if (frameWidth <= 0 || frameHeight <= 0) return maxOf(boxWidth, boxHeight)
        val scale = minOf(1.0, maxOf(boxWidth.toDouble() / frameWidth, boxHeight.toDouble() / frameHeight))
        return ceil(maxOf(frameWidth, frameHeight) * scale).toInt()
    }

    private fun MediaMetadataRetriever.frameFitting(
        atUs: Long,
        maxSizePx: Int,
        option: Int = MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
    ): Bitmap? {
        val frame = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            getScaledFrameAtTime(atUs, option, maxSizePx, maxSizePx)
        } else {
            getFrameAtTime(atUs, option)
        }
        return frame?.let { fitAndRotate(it, maxSizePx, rotationDegrees = 0) }
    }

    /** Runs [read] on a retriever opened on [uri], always released; null when the media cannot be read. */
    private fun <T> withRetriever(context: Context, uri: Uri, read: (MediaMetadataRetriever) -> T?): T? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            read(retriever)
        } catch (_: Exception) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
                // Being thrown away.
            }
        }
    }

    /**
     * Scales [source] down (never up) to fit a [maxSizePx] square, then rotates it clockwise by
     * [rotationDegrees]. [source] is recycled when a new bitmap replaces it.
     */
    fun fitAndRotate(source: Bitmap, maxSizePx: Int, rotationDegrees: Int): Bitmap {
        val scale = minOf(1f, maxSizePx.toFloat() / maxOf(source.width, source.height))
        if (scale == 1f && rotationDegrees % 360 == 0) return source
        val matrix = Matrix().apply {
            postScale(scale, scale)
            postRotate(rotationDegrees.toFloat())
        }
        val result = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        if (result !== source) source.recycle()
        return result
    }

    /** The largest power of two that keeps the long side at or above [maxSizePx]. */
    fun sampleSizeFor(width: Int, height: Int, maxSizePx: Int): Int {
        val longSide = maxOf(width, height)
        var sample = 1
        while (longSide / (sample * 2) >= maxSizePx) sample *= 2
        return sample
    }
}
