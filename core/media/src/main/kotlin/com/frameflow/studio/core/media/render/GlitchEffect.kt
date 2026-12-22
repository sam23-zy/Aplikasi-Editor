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
import kotlin.math.abs

/** The glitch of a glitch transition: bands shifted sideways and colours split, as strong as the look's glitch. */
@OptIn(UnstableApi::class)
class GlitchEffect(val window: TransitionWindow) : GlEffect {

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = GlitchShaderProgram(context, window, useHdr)

    private class GlitchShaderProgram(context: Context, private val window: TransitionWindow, useHdr: Boolean) :
        BaseGlShaderProgram(useHdr, 1) {
        private val program: GlProgram = try {
            GlProgram(context, LayerFinishEffect.LAYER_VERTEX_SHADER, GLITCH_FRAGMENT_SHADER)
        } catch (e: Exception) {
            throw VideoFrameProcessingException(e)
        }
        private val shiftLocation = program.getUniformLocation("uShift")

        override fun configure(inputWidth: Int, inputHeight: Int): Size = Size(inputWidth, inputHeight)

        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
            val amount = TransitionMotion.look(window, presentationTimeUs).glitch.coerceIn(0f, 1f)
            val shifts = GlitchPattern.shifts(GlitchPattern.stepOf(presentationTimeUs), amount)
            try {
                program.use()
                program.setSamplerTexIdUniform("uSource", inputTexId, 0)
                program.setFloatsUniformIfPresent("uSplit", floatArrayOf(GlitchPattern.split(amount)))
                program.setBufferAttribute("aFramePosition", GradeGlProgram.FULL_QUAD, 2)
                program.setBufferAttribute("aSourceCoord", GradeGlProgram.MEDIA3_CORNERS, 2)
                program.bindAttributesAndUniforms()
                // GlProgram sets one value per uniform, so the array is set by hand, after it.
                if (shiftLocation != -1) GLES20.glUniform1fv(shiftLocation, shifts.size, shifts, 0)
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
        const val GLITCH_FRAGMENT_SHADER = "shaders/frameflow_glitch.frag"
    }
}

/**
 * Where a glitch's bands are at each moment: the pattern holds for [STEP_US] and then jumps, the
 * same for every frame of a step in the preview and the export. At least one band moves in each
 * step, by a quarter to all of [MAX_SHIFT] of the width at full strength.
 */
internal object GlitchPattern {
    const val BANDS = 12
    const val STEP_US = 50_000L
    const val MAX_SHIFT = 0.08f
    const val MAX_SPLIT = 0.02f

    fun stepOf(timeUs: Long): Long = Math.floorDiv(timeUs, STEP_US)

    /** How far each band, from the top, moves right at [amount] strength, as fractions of the width. */
    fun shifts(step: Long, amount: Float): FloatArray = FloatArray(BANDS) { band ->
        val moves = band.toLong() == Math.floorMod(step, BANDS.toLong()) || unit(step, band, salt = 1) < 0.5f
        if (!moves || amount == 0f) {
            0f
        } else {
            val v = unit(step, band, salt = 2) * 2f - 1f
            val size = 0.25f + 0.75f * abs(v)
            (if (v < 0f) -size else size) * MAX_SHIFT * amount
        }
    }

    /** How far red and blue are pulled apart at [amount] strength, as a fraction of the width. */
    fun split(amount: Float): Float = MAX_SPLIT * amount

    /** A number in 0..1 that looks random but is always the same for one step, band and salt. */
    private fun unit(step: Long, band: Int, salt: Int): Float {
        var x = step * 0x9E3779B97F4A7C15uL.toLong() + band * 0xBF58476D1CE4E5B9uL.toLong() + salt * 0x94D049BB133111EBuL.toLong()
        x = (x xor (x ushr 30)) * 0xBF58476D1CE4E5B9uL.toLong()
        x = (x xor (x ushr 27)) * 0x94D049BB133111EBuL.toLong()
        x = x xor (x ushr 31)
        return (x ushr 40).toFloat() / (1L shl 24).toFloat()
    }
}
