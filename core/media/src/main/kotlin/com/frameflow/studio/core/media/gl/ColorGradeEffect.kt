package com.frameflow.studio.core.media.gl

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import com.frameflow.studio.core.media.color.Lut3d
import com.frameflow.studio.core.media.color.PreparedGrade
import com.frameflow.studio.core.model.ColorGrade

/**
 * A clip's colour grade as a Media3 effect, drawn by the same shader as photos. [lut] is the
 * look's table, or null when there is no look or it is not on this device.
 */
@OptIn(UnstableApi::class)
class ColorGradeEffect(val grade: ColorGrade, val lut: Lut3d?) : GlEffect {
    private val prepared: PreparedGrade by lazy { PreparedGrade.of(grade, lut) }

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = GradeShaderProgram(context, prepared, useHdr)

    /** A grade made only of a look that is missing draws nothing new either. */
    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean = prepared.isIdentity

    private class GradeShaderProgram(context: Context, grade: PreparedGrade, useHdr: Boolean) :
        BaseGlShaderProgram(useHdr, 1) {
        private val program: GradeGlProgram = try {
            GradeGlProgram(context).also { it.setGrade(grade) }
        } catch (e: Exception) {
            throw VideoFrameProcessingException(e)
        }
        private var step = floatArrayOf(0f, 0f)

        override fun configure(inputWidth: Int, inputHeight: Int): Size {
            step = floatArrayOf(1f / inputWidth, 1f / inputHeight)
            return Size(inputWidth, inputHeight)
        }

        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
            try {
                program.draw(inputTexId, GradeGlProgram.MEDIA3_CORNERS, step)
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
