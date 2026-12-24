package com.frameflow.studio.core.media.photo

import android.content.Context
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.UnstableApi
import com.frameflow.studio.core.media.color.LutSource
import com.frameflow.studio.core.media.gl.GlThread
import com.frameflow.studio.core.media.gl.PixelSize
import com.frameflow.studio.core.media.text.TextRenderer
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlin.math.ceil
import kotlin.math.floor

/**
 * The photo editor's picture on a screen. Call everything from the main thread; the drawing
 * happens on the preview's own GL thread, so the photo's decoded texture outlives the views
 * that show it (a turned screen does not decode it again).
 */
interface PhotoPreview {
    /** Draws into [surface] (a `TextureView`'s), [width]×[height] pixels, from now on. */
    fun attach(surface: SurfaceTexture, width: Int, height: Int)

    fun resize(width: Int, height: Int)

    /** Stops drawing into the attached surface and releases it, once nothing draws into it any more. */
    fun detach()

    /**
     * Draws [spec] (nothing when null). [view] is the part of the photo's frame the whole surface
     * shows, in fractions of the frame, and may reach past it; [before] leaves out colour and
     * layers. Requests made faster than they can be drawn are merged: the latest one wins.
     */
    fun render(spec: PhotoSpec?, view: RectF, before: Boolean)

    /** Frees the GL thread and everything on it. */
    fun release()
}

fun interface PhotoPreviewFactory {
    fun create(): PhotoPreview
}

class PhotoPreviewRendererFactory @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val lutSource: LutSource,
    private val texts: TextRenderer,
) : PhotoPreviewFactory {
    override fun create(): PhotoPreview = PhotoPreviewRenderer(context, lutSource, texts)
}

/** [PhotoPreview] with [PhotoRenderer] on a [GlThread], made when the first surface arrives. */
@OptIn(UnstableApi::class)
class PhotoPreviewRenderer(context: Context, private val lutSource: LutSource, private val texts: TextRenderer) : PhotoPreview {
    private val context = context.applicationContext
    private val lock = Any()
    private var latest: Request? = null
    private var scheduled = false
    private var gl: GlThread? = null
    private var released = false

    /** A surface handed over while there is no GL thread to draw into it; released on detach. Main thread. */
    private var unused: SurfaceTexture? = null

    // Read and written on the GL thread only.
    private var renderer: PhotoRenderer? = null
    private var target: Target? = null

    override fun attach(surface: SurfaceTexture, width: Int, height: Int) {
        val thread = thread()
        if (thread == null) {
            unused?.release()
            unused = surface
            return
        }
        thread.post {
            target?.let { old -> dropTarget(thread, old) }
            target = try {
                Target(surface, thread.createWindowSurface(surface), width, height)
            } catch (e: GlUtil.GlException) {
                Log.w(TAG, "No window surface for the photo preview", e)
                surface.release()
                null
            }
            draw(thread, synchronized(lock) { latest })
        }
    }

    override fun resize(width: Int, height: Int) {
        val thread = synchronized(lock) { gl } ?: return
        thread.post {
            target = target?.copy(width = width, height = height)
            draw(thread, synchronized(lock) { latest })
        }
    }

    override fun detach() {
        unused?.release()
        unused = null
        val thread = synchronized(lock) { gl } ?: return
        thread.post {
            target?.let { dropTarget(thread, it) }
            target = null
        }
    }

    override fun render(spec: PhotoSpec?, view: RectF, before: Boolean) {
        val thread = synchronized(lock) {
            latest = Request(spec, RectF(view), before)
            if (scheduled || gl == null) return
            scheduled = true
            gl
        } ?: return
        thread.post {
            val request = synchronized(lock) {
                scheduled = false
                latest
            }
            draw(thread, request)
        }
    }

    override fun release() {
        val thread = synchronized(lock) {
            released = true
            gl.also { gl = null }
        } ?: return
        // Closed from its own thread, after anything already queued, so the caller never waits for a decode.
        thread.post {
            target?.let { dropTarget(thread, it) }
            target = null
            renderer?.release()
            renderer = null
            thread.close()
        }
    }

    /** The GL thread, started on first use; null once released or when the device has no OpenGL ES. */
    private fun thread(): GlThread? = synchronized(lock) {
        if (released) return null
        gl ?: try {
            GlThread("photo-preview").also { gl = it }
        } catch (e: Exception) {
            Log.w(TAG, "No OpenGL ES context for the photo preview", e)
            null
        }
    }

    private fun draw(thread: GlThread, request: Request?) {
        val target = target ?: return
        try {
            thread.focus(target.egl, target.width, target.height)
            GLES20.glClearColor(0f, 0f, 0f, 0f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            val spec = request?.spec
            if (spec != null) {
                val renderer = renderer ?: PhotoRenderer(context, lutSource, texts).also { renderer = it }
                // Only the photo's frame is drawn into: layers reaching past it are cut, as in the saved file.
                val frame = frameOnSurface(request.view, target.width, target.height)
                if (frame != null) {
                    GLES20.glEnable(GLES20.GL_SCISSOR_TEST)
                    GLES20.glScissor(frame.left, target.height - frame.bottom, frame.width(), frame.height())
                    try {
                        renderer.draw(spec, PixelSize(target.width, target.height), request.view, request.before)
                    } finally {
                        GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
                    }
                }
            }
            thread.swap(target.egl)
        } catch (e: PhotoExportException) {
            Log.w(TAG, "The photo could not be read for the preview", e)
        } catch (e: GlUtil.GlException) {
            Log.w(TAG, "The photo preview could not be drawn", e)
        } catch (e: OutOfMemoryError) {
            Log.w(TAG, "Not enough memory for the photo preview", e)
        }
    }

    private fun dropTarget(thread: GlThread, old: Target) {
        runCatching { thread.destroySurface(old.egl) }
        old.surface.release()
    }

    private data class Request(val spec: PhotoSpec?, val view: RectF, val before: Boolean)

    private data class Target(val surface: SurfaceTexture, val egl: EGLSurface, val width: Int, val height: Int)

    private companion object {
        const val TAG = "PhotoPreview"
    }
}

/**
 * Where the photo's frame lies on a [width]×[height] surface that shows [view] of it, in pixels
 * with y down, cut to the surface; null when none of it shows.
 */
internal fun frameOnSurface(view: RectF, width: Int, height: Int): Rect? {
    if (view.width() <= 0f || view.height() <= 0f) return null
    val left = floor((0f - view.left) / view.width() * width).toInt().coerceIn(0, width)
    val top = floor((0f - view.top) / view.height() * height).toInt().coerceIn(0, height)
    val right = ceil((1f - view.left) / view.width() * width).toInt().coerceIn(0, width)
    val bottom = ceil((1f - view.top) / view.height() * height).toInt().coerceIn(0, height)
    return if (right > left && bottom > top) Rect(left, top, right, bottom) else null
}
