package com.frameflow.studio.core.media.photo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.ColorSpace
import android.graphics.Rect
import android.os.Build
import androidx.core.net.toUri
import com.frameflow.studio.core.media.gl.PixelSize
import java.io.InputStream

/**
 * Reads pictures as they are stored: never turned by their EXIF data, always sRGB, 8 bits a
 * channel and in ordinary memory, ready to upload as textures. A file that cannot be read gives
 * null; running out of memory is not caught.
 */
internal class PhotoDecoder(private val context: Context) {
    /** Reads parts of one picture. */
    fun interface RegionReader {
        /** [rect] of the stored picture at 1/[sampleSize] of its size, or null when it cannot be read. */
        fun decode(rect: Rect, sampleSize: Int): Bitmap?
    }

    /** The stored size, or null when the file cannot be read. */
    fun bounds(uri: String): PixelSize? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        readOrNull { open(uri)?.use { BitmapFactory.decodeStream(it, null, options) } }
        return if (options.outWidth > 0 && options.outHeight > 0) PixelSize(options.outWidth, options.outHeight) else null
    }

    /** The whole picture at 1/[sampleSize] of its size, or null when it cannot be read. */
    fun decode(uri: String, sampleSize: Int): Bitmap? =
        readOrNull { open(uri)?.use { BitmapFactory.decodeStream(it, null, options(sampleSize)) } }?.let(::eightBit)

    /**
     * Runs [block] with a reader of parts of the picture. Null when the file cannot be opened or
     * its format cannot be read in parts.
     */
    fun <T> regions(uri: String, block: (RegionReader) -> T): T? {
        val descriptor = readOrNull { context.contentResolver.openFileDescriptor(uri.toUri(), "r") } ?: return null
        return descriptor.use {
            val decoder = readOrNull {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    BitmapRegionDecoder.newInstance(descriptor)
                } else {
                    @Suppress("DEPRECATION")
                    BitmapRegionDecoder.newInstance(descriptor.fileDescriptor, false)
                }
            } ?: return@use null
            try {
                block(RegionReader { rect, sampleSize -> readOrNull { decoder.decodeRegion(rect, options(sampleSize)) }?.let(::eightBit) })
            } finally {
                decoder.recycle()
            }
        }
    }

    private fun open(uri: String): InputStream? = context.contentResolver.openInputStream(uri.toUri())

    private fun options(sampleSize: Int) = BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        inPreferredConfig = Bitmap.Config.ARGB_8888
        inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
    }

    /** The bitmap in ARGB_8888, which is what textures are uploaded from. */
    private fun eightBit(bitmap: Bitmap): Bitmap {
        if (bitmap.config == Bitmap.Config.ARGB_8888) return bitmap
        val copy = bitmap.copy(Bitmap.Config.ARGB_8888, false)
        bitmap.recycle()
        return copy
    }

    private inline fun <T> readOrNull(read: () -> T?): T? = try {
        read()
    } catch (e: Exception) {
        null
    }
}
