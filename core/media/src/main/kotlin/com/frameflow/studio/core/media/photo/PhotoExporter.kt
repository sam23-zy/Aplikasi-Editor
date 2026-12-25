package com.frameflow.studio.core.media.photo

import android.content.Context
import android.graphics.Bitmap
import android.opengl.GLES20
import android.os.Build
import androidx.annotation.OptIn
import androidx.core.graphics.createBitmap
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.UnstableApi
import com.frameflow.studio.core.media.color.LutSource
import com.frameflow.studio.core.media.gl.GlThread
import com.frameflow.studio.core.media.gl.PixelSize
import com.frameflow.studio.core.media.text.TextRenderer
import com.frameflow.studio.core.model.PhotoFormat
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Why a photo could not be saved. */
class PhotoExportException(val reason: Reason, cause: Throwable? = null) : Exception("Photo export failed: $reason", cause) {
    enum class Reason {
        /** The photo's file is gone or cannot be read. */
        MEDIA_MISSING,

        /** The size asked for is more than this device's GPU or memory can make. */
        TOO_LARGE,

        /** The picture could not be written as the chosen file type. */
        ENCODE,
    }
}

/** Saves photo projects as picture files, drawn on the GPU at full quality. */
@OptIn(UnstableApi::class)
class PhotoExporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val lutSource: LutSource,
    private val texts: TextRenderer,
) {
    /** The longest side, in decoded pixels, of one piece of the photo on the GPU. */
    internal var maxTileSide: Int = DEFAULT_TILE_SIDE

    @Volatile
    private var maxTextureSize = 0

    /**
     * The sizes this photo can be saved at, largest first: with a cut-out, retouching, perspective
     * or effects, at most [PhotoRenderer.PASS_MAX_SIDE] a side. Throws [PhotoExportException] when it cannot be read.
     */
    suspend fun sizes(spec: PhotoSpec): List<PhotoSizeOption> = withContext(Dispatchers.IO) {
        val maxSide = if (spec.needsPasses) PhotoRenderer.PASS_MAX_SIDE else Int.MAX_VALUE
        PhotoGeometry.exportSizes(croppedSize(spec), maxTextureSize(), maxPixels(), maxSide)
    }

    /**
     * Writes [spec] at [size] into [output] as [format] ([quality] 0–100; PNG ignores it).
     * A see-through photo stays see-through as PNG and WebP, and shows white behind it as JPEG,
     * which keeps no transparency. Throws [PhotoExportException]; on any failure [output] is deleted.
     */
    suspend fun export(spec: PhotoSpec, size: PixelSize, format: PhotoFormat, quality: Int, output: File) {
        withContext(Dispatchers.IO) {
            try {
                val bitmap = render(spec, size, overWhite = format == PhotoFormat.JPEG)
                try {
                    val written = output.outputStream().buffered().use { bitmap.compress(format.compressFormat(), quality.coerceIn(0, 100), it) }
                    if (!written) throw PhotoExportException(PhotoExportException.Reason.ENCODE)
                } finally {
                    bitmap.recycle()
                }
            } catch (e: IOException) {
                output.delete()
                throw PhotoExportException(PhotoExportException.Reason.ENCODE, e)
            } catch (e: Throwable) {
                output.delete()
                throw e
            }
        }
    }

    /** The photo as a JPEG with its long side at most [maxSide] (white behind see-through parts), for covers; null when it cannot be drawn. */
    suspend fun jpeg(spec: PhotoSpec, maxSide: Int = 512): ByteArray? = withContext(Dispatchers.IO) {
        try {
            val cropped = croppedSize(spec)
            val size = if (max(cropped.width, cropped.height) <= maxSide) cropped else PhotoGeometry.withLongSide(cropped, maxSide)
            val bitmap = render(spec, size, overWhite = true)
            try {
                ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, COVER_QUALITY, it) }.toByteArray()
            } finally {
                bitmap.recycle()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    private fun croppedSize(spec: PhotoSpec): PixelSize {
        val stored = PhotoDecoder(context).bounds(spec.base.uri) ?: throw PhotoExportException(PhotoExportException.Reason.MEDIA_MISSING)
        return PhotoGeometry.croppedSize(spec.base.copy(storedSize = stored), spec.transform)
    }

    /** [spec] drawn at [size]; a see-through photo over white when [overWhite], else over nothing. */
    private suspend fun render(spec: PhotoSpec, size: PixelSize, overWhite: Boolean): Bitmap {
        require(size.width > 0 && size.height > 0) { "Empty size $size" }
        if (spec.needsPasses && max(size.width, size.height) > PhotoRenderer.PASS_MAX_SIDE) {
            throw PhotoExportException(PhotoExportException.Reason.TOO_LARGE)
        }
        // Fonts load before the GL thread draws, so its texts never wait for a file.
        texts.warm(spec.texts.map { it.style.fontId }.distinct())
        return try {
            GlThread("photo-export").use { gl ->
                maxTextureSize = gl.maxTextureSize
                if (size.width > gl.maxTextureSize || size.height > gl.maxTextureSize) {
                    throw PhotoExportException(PhotoExportException.Reason.TOO_LARGE)
                }
                gl.run {
                    gl.focusPlaceholder()
                    drawToBitmap(spec, size, overWhite)
                }
            }
        } catch (e: GlUtil.GlException) {
            throw PhotoExportException(PhotoExportException.Reason.TOO_LARGE, e)
        } catch (e: OutOfMemoryError) {
            throw PhotoExportException(PhotoExportException.Reason.TOO_LARGE, e)
        }
    }

    /**
     * Draws into a framebuffer of [size], top row first, and reads it back as a bitmap (its colour
     * premultiplied, as bitmaps hold it). Runs on the GL thread.
     */
    private fun drawToBitmap(spec: PhotoSpec, size: PixelSize, overWhite: Boolean): Bitmap {
        val renderer = PhotoRenderer(context, lutSource, texts)
        var target = 0
        var framebuffer = 0
        try {
            target = GlUtil.createTexture(size.width, size.height, false)
            framebuffer = GlUtil.createFboForTexture(target)
            GlUtil.focusFramebufferUsingCurrentContext(framebuffer, size.width, size.height)
            when {
                !spec.isTransparent -> GLES20.glClearColor(0f, 0f, 0f, 1f)
                overWhite -> GLES20.glClearColor(1f, 1f, 1f, 1f)
                else -> GLES20.glClearColor(0f, 0f, 0f, 0f)
            }
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            renderer.drawForFile(spec, size, maxTileSide)
            val pixels = ByteBuffer.allocateDirect(size.width * size.height * 4).order(ByteOrder.nativeOrder())
            GLES20.glReadPixels(0, 0, size.width, size.height, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixels)
            GlUtil.checkGlError()
            // Drawn top row first, so the rows are already in a bitmap's order.
            return createBitmap(size.width, size.height).apply { copyPixelsFromBuffer(pixels) }
        } finally {
            renderer.release()
            if (framebuffer != 0) runCatching { GlUtil.deleteFbo(framebuffer) }
            if (target != 0) runCatching { GlUtil.deleteTexture(target) }
        }
    }

    private suspend fun maxTextureSize(): Int {
        if (maxTextureSize == 0) maxTextureSize = GlThread("photo-limits").use { it.maxTextureSize }
        return maxTextureSize
    }

    /** The most output pixels the free memory allows, counting the read-back copy, the bitmap and the encoder. */
    private fun maxPixels(): Long {
        val runtime = Runtime.getRuntime()
        val free = runtime.maxMemory() - (runtime.totalMemory() - runtime.freeMemory())
        return free / BYTES_PER_PIXEL_BUDGET
    }

    private fun PhotoFormat.compressFormat(): Bitmap.CompressFormat = when (this) {
        PhotoFormat.JPEG -> Bitmap.CompressFormat.JPEG
        PhotoFormat.PNG -> Bitmap.CompressFormat.PNG
        PhotoFormat.WEBP -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            @Suppress("DEPRECATION")
            Bitmap.CompressFormat.WEBP
        }
    }

    companion object {
        const val DEFAULT_TILE_SIDE = 2048
        private const val COVER_QUALITY = 85
        private const val BYTES_PER_PIXEL_BUDGET = 16L
    }
}
