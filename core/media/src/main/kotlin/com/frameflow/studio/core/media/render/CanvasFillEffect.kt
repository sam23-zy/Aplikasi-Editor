package com.frameflow.studio.core.media.render

import android.content.Context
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
 * The project's canvas colour [argb] behind the whole picture, after the last fit: what clips that
 * do not fill the frame leave empty shows it, in the preview and the export alike. The result is
 * opaque.
 */
@OptIn(UnstableApi::class)
class CanvasFillEffect(val argb: Int) : GlEffect {

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = CanvasShaderProgram(context, argb, useHdr)

    private class CanvasShaderProgram(context: Context, argb: Int, useHdr: Boolean) : BaseGlShaderProgram(useHdr, 1) {
        private val program: GlProgram = try {
            GlProgram(context, LayerFinishEffect.LAYER_VERTEX_SHADER, CANVAS_FRAGMENT_SHADER)
        } catch (e: Exception) {
            throw VideoFrameProcessingException(e)
        }
        private val canvas = LayerFinishEffect.rgbOf(argb)

        override fun configure(inputWidth: Int, inputHeight: Int): Size = Size(inputWidth, inputHeight)

        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
            try {
                program.use()
                program.setSamplerTexIdUniform("uSource", inputTexId, 0)
                program.setFloatsUniform("uCanvas", canvas)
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

    private companion object {
        const val CANVAS_FRAGMENT_SHADER = "shaders/frameflow_canvas.frag"
    }
}
