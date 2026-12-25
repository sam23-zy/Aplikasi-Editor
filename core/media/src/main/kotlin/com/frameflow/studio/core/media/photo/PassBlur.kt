package com.frameflow.studio.core.media.photo

import android.content.Context
import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.UnstableApi
import com.frameflow.studio.core.media.gl.GradeGlProgram
import com.frameflow.studio.core.media.gl.PixelSize
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * A Gaussian blur of a picture held upright in a texture (as pass textures hold it), made at a
 * reduced size so it reaches at most [MAX_TEXELS] texels there and is at most [MAX_SIDE] pixels a
 * side: across into a picture as narrow as the result, then down. The result is held upright too,
 * and is read with linear filtering. Make, use and release it on one GL thread.
 */
@OptIn(UnstableApi::class)
internal class PassBlur(private val context: Context) {
    private var program: GlProgram? = null
    private var targets: Targets? = null

    /**
     * [source], a picture of [size], blurred by [radius] of its pixels, with a sigma of half the
     * radius. Leaves its own framebuffer bound.
     */
    fun blur(source: Int, size: PixelSize, radius: Float): Int {
        val shrink = max(1f, max(radius / MAX_TEXELS, max(size.width, size.height).toFloat() / MAX_SIDE))
        val small = PixelSize(max(1, (size.width / shrink).roundToInt()), max(1, (size.height / shrink).roundToInt()))
        val texels = radius / shrink
        val targets = targets?.takeIf { it.small == small && it.tallHeight == size.height } ?: run {
            targets?.delete()
            Targets(small, size.height).also { targets = it }
        }
        targets.focusTall()
        pass(source, floatArrayOf(1f / small.width, 0f), texels)
        targets.focusSmall()
        pass(targets.tall, floatArrayOf(0f, 1f / small.height), texels)
        return targets.result
    }

    fun release() {
        targets?.delete()
        targets = null
        program?.delete()
        program = null
    }

    /** One direction of the blur, from [source] over the whole focused viewport, keeping its way up. */
    private fun pass(source: Int, step: FloatArray, texels: Float) {
        val program = program ?: GlProgram(context, VERTEX_SHADER, BLUR_SHADER).also { program = it }
        program.use()
        program.setSamplerTexIdUniform("uSource", source, 0)
        program.setFloatsUniform("uStep", step)
        program.setFloatsUniform("uRadius", floatArrayOf(texels))
        program.setBufferAttribute("aFramePosition", GradeGlProgram.FULL_QUAD, 2)
        program.setBufferAttribute("aSourceCoord", GradeGlProgram.MEDIA3_CORNERS, 2)
        program.bindAttributesAndUniforms()
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GlUtil.checkGlError()
    }

    /** The blur's two pictures: as narrow as the result and as tall as the source, then the result. */
    private class Targets(val small: PixelSize, val tallHeight: Int) {
        var tall = 0
        var result = 0
        private var tallBuffer = 0
        private var resultBuffer = 0

        init {
            try {
                tall = GlUtil.createTexture(small.width, tallHeight, false)
                tallBuffer = GlUtil.createFboForTexture(tall)
                result = GlUtil.createTexture(small.width, small.height, false)
                resultBuffer = GlUtil.createFboForTexture(result)
            } catch (e: GlUtil.GlException) {
                delete()
                throw e
            }
        }

        fun focusTall() = GlUtil.focusFramebufferUsingCurrentContext(tallBuffer, small.width, tallHeight)

        fun focusSmall() = GlUtil.focusFramebufferUsingCurrentContext(resultBuffer, small.width, small.height)

        fun delete() {
            if (tallBuffer != 0) runCatching { GlUtil.deleteFbo(tallBuffer) }
            if (resultBuffer != 0) runCatching { GlUtil.deleteFbo(resultBuffer) }
            if (tall != 0) runCatching { GlUtil.deleteTexture(tall) }
            if (result != 0) runCatching { GlUtil.deleteTexture(result) }
            tallBuffer = 0
            resultBuffer = 0
            tall = 0
            result = 0
        }
    }

    companion object {
        /** The most texels the blur reaches out at the size it is made. */
        const val MAX_TEXELS = 16f

        /** The longest side the blur is made at: a blurred picture needs no more detail. */
        const val MAX_SIDE = 1024f

        private const val VERTEX_SHADER = "shaders/frameflow_layer.vert"
        private const val BLUR_SHADER = "shaders/frameflow_blur.frag"
    }
}
