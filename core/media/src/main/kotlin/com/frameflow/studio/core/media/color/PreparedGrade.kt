package com.frameflow.studio.core.media.color

import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.HslBand
import kotlin.math.pow

/**
 * A [ColorGrade] turned into the numbers the renderers use, worked out once per grade rather
 * than once per pixel. The same numbers feed [ColorMath] and the GPU shader.
 */
class PreparedGrade private constructor(
    val grade: ColorGrade,
    /** The look's table, or null when there is no look, it is at 0%, or its table is missing. */
    val lut: Lut3d?,
    val curves: CurveTable?,
    /** Red, green and blue gains for temperature and tint; 1, 1, 1 when both are 0. */
    val whiteBalance: FloatArray,
    /** Whether any HSL band is shifted. */
    val hslOn: Boolean,
    /** Hue, saturation and luminance shift of each band, in [HslBand] order. */
    val hsl: FloatArray,
) {
    val exposureGain: Float = 2f.pow(2f * grade.adjustments.exposure)
    val brightnessExponent: Float = 2f.pow(-grade.adjustments.brightness)
    val filterIntensity: Float = if (lut == null) 0f else grade.filter?.intensity ?: 0f

    /** Renders every picture exactly as it is. */
    val isIdentity: Boolean = grade.adjustments.isIdentity && !hslOn && curves == null && lut == null

    companion object {
        fun of(grade: ColorGrade, lut: Lut3d?): PreparedGrade {
            val filter = grade.filter
            val usedLut = if (filter == null || filter.intensity <= 0f) null else lut
            val hsl = FloatArray(HslBand.entries.size * 3)
            HslBand.entries.forEachIndexed { i, band ->
                val shift = grade.hsl[band] ?: return@forEachIndexed
                hsl[i * 3] = shift.hue
                hsl[i * 3 + 1] = shift.saturation
                hsl[i * 3 + 2] = shift.luminance
            }
            val a = grade.adjustments
            return PreparedGrade(
                grade = grade,
                lut = usedLut,
                curves = CurveTable.of(grade.curves),
                whiteBalance = ColorMath.whiteBalanceGains(a.temperature, a.tint),
                hslOn = hsl.any { it != 0f },
                hsl = hsl,
            )
        }

        val Identity: PreparedGrade = of(ColorGrade(), null)
    }
}
