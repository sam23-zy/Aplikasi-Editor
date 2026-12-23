package com.frameflow.studio.core.media.edit

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.Matrix
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

/**
 * The GL side of Reverse, used only on the thread that made it. Decoded frames arrive through
 * [decoderSurface] in an external texture, are copied into RGBA textures of their own with
 * [keep], and are drawn into the encoder's input surface with [emit], in any order.
 */
internal class ReverseSurfaces(encoderInput: Surface, private val width: Int, private val height: Int) : AutoCloseable {
    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private var surface: EGLSurface = EGL14.EGL_NO_SURFACE
    private val arrivals = Semaphore(0)
    private val frameThread = HandlerThread("frameflow-reverse")
    private var surfaceTexture: SurfaceTexture? = null
    private var decoderOutput: Surface? = null
    private var externalTexture = 0
    private var framebuffer = 0
    private var external: Program? = null
    private var flat: Program? = null
    private val textureMatrix = FloatArray(16)
    private val identity = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
    private val quad: FloatBuffer = ByteBuffer.allocateDirect(QUAD.size * Float.SIZE_BYTES).order(ByteOrder.nativeOrder())
        .asFloatBuffer().apply { put(QUAD).position(0) }

    /** Where the decoder draws its frames. */
    val decoderSurface: Surface get() = checkNotNull(decoderOutput)

    init {
        try {
            open(encoderInput)
        } catch (e: Exception) {
            close()
            throw e
        }
    }

    private fun open(encoderInput: Surface) {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        check(display != EGL14.EGL_NO_DISPLAY) { "No EGL display" }
        val version = IntArray(2)
        check(EGL14.eglInitialize(display, version, 0, version, 1)) { "EGL did not start" }
        val configs = arrayOfNulls<EGLConfig>(1)
        val found = IntArray(1)
        check(EGL14.eglChooseConfig(display, CONFIG, 0, configs, 0, 1, found, 0) && found[0] > 0) { "No recordable EGL config" }
        val config = configs[0]
        context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        check(context != EGL14.EGL_NO_CONTEXT) { "No EGL context" }
        surface = EGL14.eglCreateWindowSurface(display, config, encoderInput, intArrayOf(EGL14.EGL_NONE), 0)
        check(surface != EGL14.EGL_NO_SURFACE) { "No surface for the encoder" }
        check(EGL14.eglMakeCurrent(display, surface, surface, context)) { "EGL context not made current" }

        externalTexture = newTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES)
        frameThread.start()
        val texture = SurfaceTexture(externalTexture)
        surfaceTexture = texture
        texture.setOnFrameAvailableListener({ arrivals.release() }, Handler(frameThread.looper))
        decoderOutput = Surface(texture)
        external = Program(VERTEX, EXTERNAL_FRAGMENT)
        flat = Program(VERTEX, FLAT_FRAGMENT)
        val ids = IntArray(1)
        GLES20.glGenFramebuffers(1, ids, 0)
        framebuffer = ids[0]
        checkGl("setting up")
    }

    /** Waits for the frame the decoder was just asked to draw and takes it in; false if it never came. */
    fun awaitFrame(timeoutMs: Long): Boolean {
        if (!arrivals.tryAcquire(timeoutMs, TimeUnit.MILLISECONDS)) return false
        val texture = checkNotNull(surfaceTexture)
        texture.updateTexImage()
        texture.getTransformMatrix(textureMatrix)
        return true
    }

    /** A copy of the frame last taken in, upright, in a new texture of the output size. */
    fun keep(): Int {
        val texture = newTexture(GLES20.GL_TEXTURE_2D)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, width, height, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, framebuffer)
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, texture, 0)
        try {
            check(GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) == GLES20.GL_FRAMEBUFFER_COMPLETE) { "Frame copy incomplete" }
            GLES20.glViewport(0, 0, width, height)
            draw(checkNotNull(external), GLES11Ext.GL_TEXTURE_EXTERNAL_OES, externalTexture, textureMatrix)
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            checkGl("copying a frame")
        } catch (e: Exception) {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            delete(texture)
            throw e
        }
        return texture
    }

    /** Draws [texture] into the encoder's input as the frame at [presentationNs]. */
    fun emit(texture: Int, presentationNs: Long) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glViewport(0, 0, width, height)
        draw(checkNotNull(flat), GLES20.GL_TEXTURE_2D, texture, identity)
        checkGl("drawing a frame")
        EGLExt.eglPresentationTimeANDROID(display, surface, presentationNs)
        check(EGL14.eglSwapBuffers(display, surface)) { "The encoder took no frame: EGL error ${EGL14.eglGetError()}" }
    }

    fun delete(texture: Int) {
        GLES20.glDeleteTextures(1, intArrayOf(texture), 0)
    }

    override fun close() {
        decoderOutput?.release()
        decoderOutput = null
        surfaceTexture?.release()
        surfaceTexture = null
        frameThread.quitSafely()
        if (display == EGL14.EGL_NO_DISPLAY) return
        if (context != EGL14.EGL_NO_CONTEXT && EGL14.eglGetCurrentContext() == context) {
            external?.release()
            flat?.release()
            if (framebuffer != 0) GLES20.glDeleteFramebuffers(1, intArrayOf(framebuffer), 0)
            if (externalTexture != 0) delete(externalTexture)
        }
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
        if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
        // The display is the process's, shared with the player and export: it is not terminated.
        EGL14.eglReleaseThread()
        surface = EGL14.EGL_NO_SURFACE
        context = EGL14.EGL_NO_CONTEXT
        display = EGL14.EGL_NO_DISPLAY
    }

    private fun draw(program: Program, target: Int, texture: Int, matrix: FloatArray) {
        GLES20.glUseProgram(program.id)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(target, texture)
        GLES20.glUniform1i(program.sampler, 0)
        GLES20.glUniformMatrix4fv(program.textureMatrix, 1, false, matrix, 0)
        quad.position(0)
        GLES20.glVertexAttribPointer(program.position, 2, GLES20.GL_FLOAT, false, STRIDE, quad)
        GLES20.glEnableVertexAttribArray(program.position)
        quad.position(2)
        GLES20.glVertexAttribPointer(program.coordinate, 2, GLES20.GL_FLOAT, false, STRIDE, quad)
        GLES20.glEnableVertexAttribArray(program.coordinate)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(program.position)
        GLES20.glDisableVertexAttribArray(program.coordinate)
        GLES20.glBindTexture(target, 0)
    }

    private fun newTexture(target: Int): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        GLES20.glBindTexture(target, ids[0])
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        return ids[0]
    }

    private class Program(vertex: String, fragment: String) {
        val id: Int = GLES20.glCreateProgram()
        val position: Int
        val coordinate: Int
        val textureMatrix: Int
        val sampler: Int

        init {
            val shaders = listOf(shader(GLES20.GL_VERTEX_SHADER, vertex), shader(GLES20.GL_FRAGMENT_SHADER, fragment))
            shaders.forEach { GLES20.glAttachShader(id, it) }
            GLES20.glLinkProgram(id)
            shaders.forEach { GLES20.glDeleteShader(it) }
            val linked = IntArray(1)
            GLES20.glGetProgramiv(id, GLES20.GL_LINK_STATUS, linked, 0)
            check(linked[0] == GLES20.GL_TRUE) { "Reverse program did not link: ${GLES20.glGetProgramInfoLog(id)}" }
            position = GLES20.glGetAttribLocation(id, "aPosition")
            coordinate = GLES20.glGetAttribLocation(id, "aCoordinate")
            textureMatrix = GLES20.glGetUniformLocation(id, "uTextureMatrix")
            sampler = GLES20.glGetUniformLocation(id, "uTexture")
        }

        fun release() = GLES20.glDeleteProgram(id)

        private fun shader(type: Int, source: String): Int {
            val shader = GLES20.glCreateShader(type)
            GLES20.glShaderSource(shader, source)
            GLES20.glCompileShader(shader)
            val compiled = IntArray(1)
            GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0)
            check(compiled[0] == GLES20.GL_TRUE) { "Reverse shader did not compile: ${GLES20.glGetShaderInfoLog(shader)}" }
            return shader
        }
    }

    private companion object {
        /** x, y, u, v for a strip over the whole target. */
        val QUAD = floatArrayOf(-1f, -1f, 0f, 0f, 1f, -1f, 1f, 0f, -1f, 1f, 0f, 1f, 1f, 1f, 1f, 1f)
        const val STRIDE = 4 * Float.SIZE_BYTES

        val CONFIG = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGLExt.EGL_RECORDABLE_ANDROID, 1,
            EGL14.EGL_NONE,
        )

        const val VERTEX = """
attribute vec4 aPosition;
attribute vec4 aCoordinate;
uniform mat4 uTextureMatrix;
varying vec2 vCoordinate;
void main() {
    gl_Position = aPosition;
    vCoordinate = (uTextureMatrix * aCoordinate).xy;
}
"""

        const val EXTERNAL_FRAGMENT = """
#extension GL_OES_EGL_image_external : require
precision mediump float;
varying vec2 vCoordinate;
uniform samplerExternalOES uTexture;
void main() {
    gl_FragColor = texture2D(uTexture, vCoordinate);
}
"""

        const val FLAT_FRAGMENT = """
precision mediump float;
varying vec2 vCoordinate;
uniform sampler2D uTexture;
void main() {
    gl_FragColor = texture2D(uTexture, vCoordinate);
}
"""

        fun checkGl(doing: String) {
            val error = GLES20.glGetError()
            check(error == GLES20.GL_NO_ERROR) { "GL error 0x${Integer.toHexString(error)} $doing" }
        }
    }
}
