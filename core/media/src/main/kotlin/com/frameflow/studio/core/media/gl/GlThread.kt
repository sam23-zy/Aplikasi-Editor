package com.frameflow.studio.core.media.gl

import android.opengl.EGL14
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.UnstableApi
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * One OpenGL ES context (3 when the device has it, else 2) living on its own thread. Every GL
 * call for it runs through [run] or [post]. Close it when done: that frees the context and ends
 * the thread.
 */
@OptIn(UnstableApi::class)
class GlThread(name: String) : AutoCloseable {
    private val thread = HandlerThread(name).apply { start() }
    private val handler = Handler(thread.looper)
    private lateinit var display: EGLDisplay
    private lateinit var context: EGLContext
    private lateinit var placeholder: EGLSurface
    private var closed = false

    /** 3 or 2. */
    var glesVersion: Int = 0
        private set

    /** The widest and tallest texture this context takes. */
    var maxTextureSize: Int = 0
        private set

    init {
        val setUp = FutureTask {
            display = GlUtil.getDefaultEglDisplay()
            context = try {
                GlUtil.createEglContext(EGL14.EGL_NO_CONTEXT, display, 3, GlUtil.EGL_CONFIG_ATTRIBUTES_RGBA_8888)
                    .also { glesVersion = 3 }
            } catch (e: GlUtil.GlException) {
                GlUtil.createEglContext(EGL14.EGL_NO_CONTEXT, display, 2, GlUtil.EGL_CONFIG_ATTRIBUTES_RGBA_8888)
                    .also { glesVersion = 2 }
            }
            placeholder = GlUtil.createFocusedPlaceholderEglSurface(context, display)
            val size = IntArray(1)
            GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, size, 0)
            maxTextureSize = size[0]
        }
        handler.post(setUp)
        try {
            setUp.get(SET_UP_TIMEOUT_S, TimeUnit.SECONDS)
        } catch (e: ExecutionException) {
            thread.quitSafely()
            throw e.cause ?: e
        }
    }

    /** Runs [block] on the GL thread and returns what it returns, or throws what it throws. */
    suspend fun <T> run(block: () -> T): T = suspendCancellableCoroutine { continuation ->
        val posted = handler.post {
            try {
                continuation.resume(block())
            } catch (e: Throwable) {
                continuation.resumeWithException(e)
            }
        }
        if (!posted) continuation.resumeWithException(IllegalStateException("The GL thread has ended"))
    }

    /** Queues [block] on the GL thread. */
    fun post(block: () -> Unit) {
        handler.post(block)
    }

    /** Makes the context current with no window, for drawing into textures. Call on the GL thread. */
    fun focusPlaceholder() {
        GlUtil.focusEglSurface(display, context, placeholder, 1, 1)
    }

    /** A window surface that draws into [surface], a `SurfaceTexture` or `Surface`. Call on the GL thread. */
    fun createWindowSurface(surface: Any): EGLSurface =
        GlUtil.createEglSurface(display, surface, C.COLOR_TRANSFER_SDR, false)

    /** Makes the context current on [surface], with the viewport [width]×[height]. Call on the GL thread. */
    fun focus(surface: EGLSurface, width: Int, height: Int) {
        GlUtil.focusEglSurface(display, context, surface, width, height)
    }

    /** Shows what was drawn into [surface]. Call on the GL thread. */
    fun swap(surface: EGLSurface) {
        EGL14.eglSwapBuffers(display, surface)
    }

    /** Frees a surface from [createWindowSurface]; the context moves to the placeholder. Call on the GL thread. */
    fun destroySurface(surface: EGLSurface) {
        focusPlaceholder()
        GlUtil.destroyEglSurface(display, surface)
    }

    override fun close() {
        if (closed) return
        closed = true
        val tearDown = FutureTask {
            runCatching { GlUtil.destroyEglSurface(display, placeholder) }
            runCatching { GlUtil.destroyEglContext(display, context) }
            // Frees this thread's EGL state; the display stays, as other contexts share it.
            EGL14.eglReleaseThread()
        }
        if (Looper.myLooper() == thread.looper) {
            tearDown.run()
        } else {
            handler.post(tearDown)
            runCatching { tearDown.get(SET_UP_TIMEOUT_S, TimeUnit.SECONDS) }
        }
        thread.quitSafely()
    }

    private companion object {
        const val SET_UP_TIMEOUT_S = 10L
    }
}
