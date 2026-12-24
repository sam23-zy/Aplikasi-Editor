package com.frameflow.studio.core.media.render

import android.content.Context
import android.graphics.Color
import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import com.frameflow.studio.core.media.gl.GradeGlProgram

/**
 * The last effect of a layer taking part in a transition, after the fit: the picture over the
 * opaque [backdropArgb], the canvas colour, when [opaque] (so its letterbox never shows the layer
 * beneath), mixed toward the dip colour, then cut by the wipe's edge or the circle, as
 * [TransitionMotion] has them at each frame's time.
 */
@OptIn(UnstableApi::class)
class LayerFinishEffect(
    val window: TransitionWindow,
    val opaque: Boolean = true,
    val backdropArgb: Int = Color.BLACK,
) : GlEffect {

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = FinishShaderProgram(context, this, useHdr)

    private class FinishShaderProgram(context: Context, private val effect: LayerFinishEffect, useHdr: Boolean) :
        BaseGlShaderProgram(useHdr, 1) {
        private val program: GlProgram = try {
            GlProgram(context, LAYER_VERTEX_SHADER, FINISH_FRAGMENT_SHADER)
        } catch (e: Exception) {
            throw VideoFrameProcessingException(e)
        }
        private var aspect = 1f

        override fun configure(inputWidth: Int, inputHeight: Int): Size {
            aspect = inputWidth.toFloat() / inputHeight
            return Size(inputWidth, inputHeight)
        }

        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
            val look = TransitionMotion.look(effect.window, presentationTimeUs)
            val wipe = look.wipe
            val circle = look.circle
            try {
                program.use()
                program.setSamplerTexIdUniform("uSource", inputTexId, 0)
                program.setFloatsUniformIfPresent("uOpaque", floatArrayOf(if (effect.opaque) 1f else 0f))
                program.setFloatsUniformIfPresent("uBackdrop", rgbOf(effect.backdropArgb))
                program.setFloatsUniformIfPresent("uDipColor", rgbOf(look.dipArgb))
                program.setFloatsUniformIfPresent("uDip", floatArrayOf(look.dip.coerceIn(0f, 1f)))
                when {
                    wipe != null -> {
                        program.setFloatsUniformIfPresent("uShape", floatArrayOf(1f))
                        program.setFloatsUniformIfPresent("uAxis", axisOf(wipe.direction))
                        program.setFloatsUniformIfPresent("uEdge", floatArrayOf(wipe.edge))
                        program.setFloatsUniformIfPresent("uFeather", floatArrayOf(WIPE_FEATHER))
                    }
                    circle != null -> {
                        program.setFloatsUniformIfPresent("uShape", floatArrayOf(2f))
                        program.setFloatsUniformIfPresent("uEdge", floatArrayOf(circle))
                        program.setFloatsUniformIfPresent("uFeather", floatArrayOf(CIRCLE_FEATHER))
                    }
                    else -> program.setFloatsUniformIfPresent("uShape", floatArrayOf(0f))
                }
                program.setFloatsUniformIfPresent("uAspect", floatArrayOf(aspect))
                program.setBufferAttribute("aFramePosition", GradeGlProgram.FULL_QUAD, 2)
                program.setBufferAttribute("aSourceCoord", GradeGlProgram.MEDIA3_CORNERS, 2)
                program.bindAttributesAndUniforms()
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
                GlUtil.checkGlError()
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(e, presentationTimeUs)
            }
        }

        override fun release() {
            super.release()
            try {
                program.delete()
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(e)
            }
        }
    }

    internal companion object {
        const val LAYER_VERTEX_SHADER = "shaders/frameflow_layer.vert"
        const val FINISH_FRAGMENT_SHADER = "shaders/frameflow_finish.frag"
        const val WIPE_FEATHER = 0.04f
        const val CIRCLE_FEATHER = 0.03f

        fun rgbOf(argb: Int): FloatArray = floatArrayOf(Color.red(argb) / 255f, Color.green(argb) / 255f, Color.blue(argb) / 255f)

        /** The wipe's measure across the frame (y down) as dot(xy, frame) + z: it shows what is below the edge. */
        fun axisOf(direction: WipeDirection): FloatArray = when (direction) {
            WipeDirection.RIGHT -> floatArrayOf(1f, 0f, 0f)
            WipeDirection.LEFT -> floatArrayOf(-1f, 0f, 1f)
            WipeDirection.DOWN -> floatArrayOf(0f, 1f, 0f)
            WipeDirection.UP -> floatArrayOf(0f, -1f, 1f)
        }
    }
}
