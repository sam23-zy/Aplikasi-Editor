package com.frameflow.studio.core.media.gl

import android.content.Context
import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.UnstableApi
import com.frameflow.studio.core.media.color.CurveTable
import com.frameflow.studio.core.media.color.Lut3d
import com.frameflow.studio.core.media.color.PreparedGrade
import java.nio.ByteBuffer

/**
 * The colour grade shader, ready to draw. Create, use and release it on one thread with a
 * current GL context; it draws over the whole of the current viewport.
 */
@OptIn(UnstableApi::class)
class GradeGlProgram(context: Context) {
    private val program = GlProgram(context, VERTEX_SHADER, FRAGMENT_SHADER)
    private val hslLocation = program.getUniformLocation("uHsl")
    private val curveTexture = newTexture()
    private val lutTexture = newTexture()
    private var uploadedCurves: CurveTable? = null
    private var uploadedLut: Lut3d? = null
    private var grade: PreparedGrade = PreparedGrade.Identity

    init {
        // The shader always reads both tables, so each starts as one that changes nothing.
        upload(curveTexture, CurveTable.ENTRIES, 1, GradeUniforms.curveTexture(IDENTITY_CURVES))
        upload(lutTexture, 2 * 2, 2, GradeUniforms.lutAtlas(Lut3d.identity(2)))
    }

    /** The grade the next draws use. A table is uploaded only when it is not the one already there. */
    fun setGrade(grade: PreparedGrade) {
        this.grade = grade
        val curves = grade.curves
        if (curves != null && curves !== uploadedCurves) {
            upload(curveTexture, CurveTable.ENTRIES, 1, GradeUniforms.curveTexture(curves))
            uploadedCurves = curves
        }
        val lut = grade.lut
        if (lut != null && lut !== uploadedLut) {
            upload(lutTexture, lut.size * lut.size, lut.size, GradeUniforms.lutAtlas(lut))
            uploadedLut = lut
        }
    }

    /**
     * Draws [sourceTexId] graded over the whole viewport. [sourceCorners] are the u, v the output
     * frame's top-left, top-right, bottom-left and bottom-right corners read; [sourceStep] is one
     * output pixel in source texture units, for sharpening.
     */
    fun draw(sourceTexId: Int, sourceCorners: FloatArray, sourceStep: FloatArray) =
        draw(sourceTexId, FULL_QUAD, sourceCorners, FULL_FRAME, sourceStep, mipmapped = false)

    /**
     * Draws [sourceTexId] graded into a quad. Each array lists the top-left, top-right,
     * bottom-left and bottom-right corners: [quad] in NDC, [sourceCorners] as source u, v, and
     * [frameCorners] as fractions of the photo's frame (y down), which place the vignette. A
     * [mipmapped] source is read through its mipmaps.
     */
    fun draw(
        sourceTexId: Int,
        quad: FloatArray,
        sourceCorners: FloatArray,
        frameCorners: FloatArray,
        sourceStep: FloatArray,
        mipmapped: Boolean,
    ) {
        val a = grade.grade.adjustments
        program.use()
        program.setSamplerTexIdUniform("uSource", sourceTexId, 0)
        program.setSamplerTexIdUniform("uCurves", curveTexture, 1)
        program.setSamplerTexIdUniform("uLut", lutTexture, 2)
        program.setFloatsUniformIfPresent("uSourceStep", sourceStep)
        program.setFloatsUniformIfPresent("uExposureGain", floatArrayOf(grade.exposureGain))
        program.setFloatsUniformIfPresent("uWhiteBalance", grade.whiteBalance)
        program.setFloatsUniformIfPresent("uContrast", floatArrayOf(a.contrast))
        program.setFloatsUniformIfPresent("uHighlights", floatArrayOf(a.highlights))
        program.setFloatsUniformIfPresent("uShadows", floatArrayOf(a.shadows))
        program.setFloatsUniformIfPresent("uBlack", floatArrayOf(-0.1f * a.blacks))
        program.setFloatsUniformIfPresent("uWhite", floatArrayOf(1f - 0.2f * a.whites))
        program.setFloatsUniformIfPresent("uBrightnessExp", floatArrayOf(grade.brightnessExponent))
        program.setFloatsUniformIfPresent("uSaturation", floatArrayOf(a.saturation))
        program.setFloatsUniformIfPresent("uSharpen", floatArrayOf(a.sharpness))
        program.setFloatsUniformIfPresent("uVignette", floatArrayOf(a.vignette))
        program.setIntUniform("uHslOn", if (grade.hslOn) 1 else 0)
        program.setIntUniform("uCurvesOn", if (grade.curves != null) 1 else 0)
        program.setIntUniform("uLutOn", if (grade.lut != null) 1 else 0)
        program.setFloatsUniformIfPresent("uLutSize", floatArrayOf((grade.lut?.size ?: 2).toFloat()))
        program.setFloatsUniformIfPresent("uLutIntensity", floatArrayOf(grade.filterIntensity))
        // Top-left, top-right, bottom-left, bottom-right is a strip of two triangles.
        program.setBufferAttribute("aFramePosition", quad, 2)
        program.setBufferAttribute("aSourceCoord", sourceCorners, 2)
        program.setBufferAttribute("aFrameCoord", frameCorners, 2)
        program.bindAttributesAndUniforms()
        // GlProgram binds every sampler with plain linear filtering; a mipmapped source gets its
        // mipmaps back.
        if (mipmapped) useMipmaps(sourceTexId)
        // GlProgram sets one value per uniform, so the HSL array is set by hand, after it.
        if (hslLocation != -1) GLES20.glUniform1fv(hslLocation, grade.hsl.size, grade.hsl, 0)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GlUtil.checkGlError()
    }

    fun release() {
        program.delete()
        GlUtil.deleteTexture(curveTexture)
        GlUtil.deleteTexture(lutTexture)
    }

    private fun newTexture(): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, ids[0])
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GlUtil.checkGlError()
        return ids[0]
    }

    private fun upload(texture: Int, width: Int, height: Int, pixels: ByteBuffer) {
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture)
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, width, height, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixels)
        GlUtil.checkGlError()
    }

    companion object {
        const val VERTEX_SHADER = "shaders/frameflow_grade.vert"
        const val FRAGMENT_SHADER = "shaders/frameflow_grade.frag"

        /** The output frame's corners reading a Media3 frame texture as it is (its v = 0 is the bottom). */
        val MEDIA3_CORNERS = floatArrayOf(0f, 1f, 1f, 1f, 0f, 0f, 1f, 0f)

        /** The whole viewport, top-left, top-right, bottom-left, bottom-right, in NDC. */
        val FULL_QUAD = floatArrayOf(-1f, 1f, 1f, 1f, -1f, -1f, 1f, -1f)

        /** The whole frame, in the same order, as fractions with y down. */
        val FULL_FRAME = floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f)

        /**
         * Reads the 2D texture [texId] (bound on unit 0) through its mipmaps. Call after
         * GlProgram binds its samplers, which resets the filtering.
         */
        internal fun useMipmaps(texId: Int) {
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_LINEAR)
        }

        private val IDENTITY_CURVES = FloatArray(CurveTable.ENTRIES) { it / (CurveTable.ENTRIES - 1f) }
            .let { line -> CurveTable(line, line, line) }
    }
}
