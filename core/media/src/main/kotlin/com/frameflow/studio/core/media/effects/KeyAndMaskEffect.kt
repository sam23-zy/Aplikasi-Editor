package com.frameflow.studio.core.media.effects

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
import com.frameflow.studio.core.model.ChromaKey
import com.frameflow.studio.core.model.LayerMask

/**
 * Key, then mask, in one pass over an overlay's own picture, before its fit: the colour despilled,
 * the opacity multiplied. The maths are [KeyMaths]'s; the mask is measured on the picture as it
 * comes to this pass, after its crop and turns.
 */
@OptIn(UnstableApi::class)
class KeyAndMaskEffect(val key: ChromaKey?, val mask: LayerMask?) : GlEffect {

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = KeyMaskShaderProgram(context, key, mask, useHdr)

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean = key == null && mask == null

    private class KeyMaskShaderProgram(context: Context, private val key: ChromaKey?, private val mask: LayerMask?, useHdr: Boolean) :
        BaseGlShaderProgram(useHdr, 1) {
        private val program: GlProgram = try {
            GlProgram(context, EffectShaders.VERTEX, FRAGMENT_SHADER)
        } catch (e: Exception) {
            throw VideoFrameProcessingException(e)
        }
        private val keyed = key?.let(KeyMaths::keyUniforms)
        private var masked: KeyMaths.MaskUniforms? = null
        private var aspect = 1f

        override fun configure(inputWidth: Int, inputHeight: Int): Size {
            aspect = inputWidth.toFloat() / inputHeight
            masked = mask?.let { KeyMaths.maskUniforms(it, aspect) }
            return Size(inputWidth, inputHeight)
        }

        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
            try {
                program.use()
                program.setSamplerTexIdUniform("uSource", inputTexId, 0)
                program.setFloatsUniformIfPresent("uKeyOn", floatArrayOf(if (keyed != null) 1f else 0f))
                keyed?.let { k ->
                    program.setFloatsUniformIfPresent("uKeyChroma", k.chroma)
                    program.setFloatsUniformIfPresent("uKeyEdge", floatArrayOf(k.edge))
                    program.setFloatsUniformIfPresent("uKeyEnd", floatArrayOf(k.end))
                    program.setFloatsUniformIfPresent("uSpillEnd", floatArrayOf(k.spillEnd))
                    program.setFloatsUniformIfPresent("uSpill", floatArrayOf(k.spill))
                }
                val m = masked
                program.setFloatsUniformIfPresent("uMaskOn", floatArrayOf(if (m != null) 1f else 0f))
                if (m != null) {
                    program.setFloatsUniformIfPresent("uMaskShape", floatArrayOf(m.shape.toFloat()))
                    program.setFloatsUniformIfPresent("uMaskCenter", m.center)
                    program.setFloatsUniformIfPresent("uMaskSize", m.size)
                    program.setFloatsUniformIfPresent("uMaskTurn", m.turn)
                    program.setFloatsUniformIfPresent("uMaskFeather", floatArrayOf(m.feather))
                    program.setFloatsUniformIfPresent("uMaskRadius", floatArrayOf(m.radius))
                    program.setFloatsUniformIfPresent("uMaskInvert", floatArrayOf(if (m.invert) 1f else 0f))
                    program.setFloatsUniformIfPresent("uAspect", floatArrayOf(aspect))
                }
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
        const val FRAGMENT_SHADER = "shaders/frameflow_keymask.frag"
    }
}
