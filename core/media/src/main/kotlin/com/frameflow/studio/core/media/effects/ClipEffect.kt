package com.frameflow.studio.core.media.effects

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import com.frameflow.studio.core.media.gl.PixelSize
import com.frameflow.studio.core.model.EffectChoice

/**
 * [choice] on a clip, drawn over its whole picture before the fit; its time counts from
 * [clipStartUs], so a transition's two parts continue. An effect at no intensity is skipped.
 */
@OptIn(UnstableApi::class)
class ClipEffect(val choice: EffectChoice, val clipStartUs: Long) : GlEffect {

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = EffectShaderProgram(context, choice, clipStartUs, useHdr)

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean = choice.intensity <= 0f

    private class EffectShaderProgram(context: Context, private val choice: EffectChoice, private val clipStartUs: Long, useHdr: Boolean) :
        BaseGlShaderProgram(useHdr, 1) {
        private val program: EffectProgram = try {
            EffectProgram(context, choice.kind)
        } catch (e: Exception) {
            throw VideoFrameProcessingException(e)
        }
        private var size = PixelSize(1, 1)

        override fun configure(inputWidth: Int, inputHeight: Int): Size {
            size = PixelSize(inputWidth, inputHeight)
            return Size(inputWidth, inputHeight)
        }

        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
            try {
                // A clip's picture is its whole frame until the fit.
                program.draw(inputTexId, size, size, choice.intensity, presentationTimeUs - clipStartUs)
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(e, presentationTimeUs)
            }
        }

        override fun release() {
            super.release()
            try {
                program.release()
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(e)
            }
        }
    }
}
