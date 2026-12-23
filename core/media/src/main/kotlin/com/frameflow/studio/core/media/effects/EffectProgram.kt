package com.frameflow.studio.core.media.effects

import android.content.Context
import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.UnstableApi
import com.frameflow.studio.core.media.gl.GradeGlProgram
import com.frameflow.studio.core.media.gl.PixelSize
import com.frameflow.studio.core.model.EffectKind

/**
 * One kind's program. Every shader declares uSource (sampler2D), uIntensity (0..1), uTime
 * (seconds), uFrameSize (the whole frame in this pass's pixels: w, h) and uTexelSize (1/w, 1/h of
 * the input); the per-frame values of [EffectUniforms] go in uSeed, uPhase and uMotion, and
 * GLITCH also gets Part A's uShift[12] and uSplit. Create, use and release it on one thread with
 * a current GL context; video clips and photos draw with the same programs.
 */
@OptIn(UnstableApi::class)
class EffectProgram(context: Context, val kind: EffectKind) {
    private val program = GlProgram(context, EffectShaders.VERTEX, EffectShaders.fragmentOf(kind))
    private val shiftLocation = program.getUniformLocation("uShift")

    /**
     * Draws [inputTexId] (of [inputSize] pixels) with the effect into [quad] (NDC) of the current
     * viewport, reading [source] (u, v of the top-left, top-right, bottom-left and bottom-right
     * corners). [frameSize] is the whole frame the effect is sized to, [timeUs] the time since the
     * clip's start.
     */
    fun draw(
        inputTexId: Int,
        inputSize: PixelSize,
        frameSize: PixelSize,
        intensity: Float,
        timeUs: Long,
        quad: FloatArray = GradeGlProgram.FULL_QUAD,
        source: FloatArray = GradeGlProgram.MEDIA3_CORNERS,
    ) {
        val uniforms = EffectUniforms.at(kind, intensity, timeUs)
        program.use()
        program.setSamplerTexIdUniform("uSource", inputTexId, 0)
        program.setFloatsUniformIfPresent("uIntensity", floatArrayOf(intensity.coerceIn(0f, 1f)))
        program.setFloatsUniformIfPresent("uTime", floatArrayOf(uniforms.timeSeconds))
        program.setFloatsUniformIfPresent("uFrameSize", floatArrayOf(frameSize.width.toFloat(), frameSize.height.toFloat()))
        program.setFloatsUniformIfPresent("uTexelSize", floatArrayOf(1f / inputSize.width, 1f / inputSize.height))
        program.setFloatsUniformIfPresent("uSeed", floatArrayOf(uniforms.seed))
        program.setFloatsUniformIfPresent("uPhase", floatArrayOf(uniforms.phase))
        program.setFloatsUniformIfPresent("uMotion", uniforms.motion)
        program.setFloatsUniformIfPresent("uSplit", floatArrayOf(uniforms.split))
        program.setBufferAttribute("aFramePosition", quad, 2)
        program.setBufferAttribute("aSourceCoord", source, 2)
        program.bindAttributesAndUniforms()
        // GlProgram sets one value per uniform, so the array is set by hand, after it.
        if (shiftLocation != -1) GLES20.glUniform1fv(shiftLocation, uniforms.shifts.size, uniforms.shifts, 0)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GlUtil.checkGlError()
    }

    fun release() {
        program.delete()
    }
}
