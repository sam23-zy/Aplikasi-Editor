package com.frameflow.studio.core.model

import kotlinx.serialization.Serializable

/** A colour adjustment, in the order the editor lists them, with its range; 0 changes nothing. */
enum class Adjustment(val min: Float, val max: Float) {
    EXPOSURE(-1f, 1f),
    BRIGHTNESS(-1f, 1f),
    CONTRAST(-1f, 1f),
    HIGHLIGHTS(-1f, 1f),
    SHADOWS(-1f, 1f),
    WHITES(-1f, 1f),
    BLACKS(-1f, 1f),
    SATURATION(-1f, 1f),
    TEMPERATURE(-1f, 1f),
    TINT(-1f, 1f),
    SHARPNESS(0f, 1f),
    VIGNETTE(-1f, 1f),
}

/** The colour adjustments of a photo or clip. Every value at 0 changes nothing. */
@Serializable
data class Adjustments(
    val exposure: Float = 0f,
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    val whites: Float = 0f,
    val blacks: Float = 0f,
    val saturation: Float = 0f,
    val temperature: Float = 0f,
    val tint: Float = 0f,
    val sharpness: Float = 0f,
    val vignette: Float = 0f,
) {
    operator fun get(adjustment: Adjustment): Float = when (adjustment) {
        Adjustment.EXPOSURE -> exposure
        Adjustment.BRIGHTNESS -> brightness
        Adjustment.CONTRAST -> contrast
        Adjustment.HIGHLIGHTS -> highlights
        Adjustment.SHADOWS -> shadows
        Adjustment.WHITES -> whites
        Adjustment.BLACKS -> blacks
        Adjustment.SATURATION -> saturation
        Adjustment.TEMPERATURE -> temperature
        Adjustment.TINT -> tint
        Adjustment.SHARPNESS -> sharpness
        Adjustment.VIGNETTE -> vignette
    }

    /** This with [adjustment] set to [value], clamped to its range; a value that is not a number changes nothing. */
    fun with(adjustment: Adjustment, value: Float): Adjustments {
        if (!value.isFinite()) return this
        // -0 would make an untouched grade compare unequal to the default one.
        val v = value.coerceIn(adjustment.min, adjustment.max).let { if (it == 0f) 0f else it }
        return when (adjustment) {
            Adjustment.EXPOSURE -> copy(exposure = v)
            Adjustment.BRIGHTNESS -> copy(brightness = v)
            Adjustment.CONTRAST -> copy(contrast = v)
            Adjustment.HIGHLIGHTS -> copy(highlights = v)
            Adjustment.SHADOWS -> copy(shadows = v)
            Adjustment.WHITES -> copy(whites = v)
            Adjustment.BLACKS -> copy(blacks = v)
            Adjustment.SATURATION -> copy(saturation = v)
            Adjustment.TEMPERATURE -> copy(temperature = v)
            Adjustment.TINT -> copy(tint = v)
            Adjustment.SHARPNESS -> copy(sharpness = v)
            Adjustment.VIGNETTE -> copy(vignette = v)
        }
    }

    val isIdentity: Boolean get() = Adjustment.entries.all { get(it) == 0f }

    val isValid: Boolean
        get() = Adjustment.entries.all { adjustment ->
            val value = get(adjustment)
            value.isFinite() && value >= adjustment.min && value <= adjustment.max
        }
}

/** A range of hues the HSL tool shifts, centred on [centerDegrees] of the colour wheel. */
@Serializable
enum class HslBand(val centerDegrees: Float) {
    RED(0f),
    ORANGE(30f),
    YELLOW(60f),
    GREEN(120f),
    AQUA(180f),
    BLUE(240f),
    PURPLE(270f),
    MAGENTA(300f),
}

/** How one [HslBand] changes: hue, saturation and luminance, each −1..1. */
@Serializable
data class HslShift(
    val hue: Float = 0f,
    val saturation: Float = 0f,
    val luminance: Float = 0f,
) {
    val isIdentity: Boolean get() = hue == 0f && saturation == 0f && luminance == 0f

    val isValid: Boolean get() = listOf(hue, saturation, luminance).all { it.isFinite() && it >= -1f && it <= 1f }
}

/** A point of a tone curve: input [x] gives output [y], both 0..1. */
@Serializable
data class CurvePoint(val x: Float, val y: Float)

enum class CurveChannel { MASTER, RED, GREEN, BLUE }

/** Tone curves: [master] applies to all channels, then each channel's own curve. */
@Serializable
data class ToneCurves(
    val master: List<CurvePoint> = Straight,
    val red: List<CurvePoint> = Straight,
    val green: List<CurvePoint> = Straight,
    val blue: List<CurvePoint> = Straight,
) {
    fun points(channel: CurveChannel): List<CurvePoint> = when (channel) {
        CurveChannel.MASTER -> master
        CurveChannel.RED -> red
        CurveChannel.GREEN -> green
        CurveChannel.BLUE -> blue
    }

    fun with(channel: CurveChannel, points: List<CurvePoint>): ToneCurves = when (channel) {
        CurveChannel.MASTER -> copy(master = points)
        CurveChannel.RED -> copy(red = points)
        CurveChannel.GREEN -> copy(green = points)
        CurveChannel.BLUE -> copy(blue = points)
    }

    /** Every curve leaves its input as it is. */
    val isIdentity: Boolean get() = all.all { curve -> curve.all { it.y == it.x } }

    val isValid: Boolean get() = all.all(::isValidCurve)

    private val all: List<List<CurvePoint>> get() = listOf(master, red, green, blue)

    companion object {
        val Straight: List<CurvePoint> = listOf(CurvePoint(0f, 0f), CurvePoint(1f, 1f))

        const val MAX_POINTS = 16

        /** 2..[MAX_POINTS] points from x = 0 to x = 1, x strictly increasing, y in 0..1. */
        fun isValidCurve(points: List<CurvePoint>): Boolean {
            if (points.size !in 2..MAX_POINTS) return false
            if (points.any { !it.x.isFinite() || !it.y.isFinite() || it.y < 0f || it.y > 1f }) return false
            if (points.first().x != 0f || points.last().x != 1f) return false
            return points.zipWithNext().all { (a, b) -> b.x > a.x }
        }
    }
}

/** A look: a built-in one (`builtin:<name>`) or an imported LUT (`lut:<id>`), mixed in at [intensity]. */
@Serializable
data class FilterChoice(val id: String, val intensity: Float = 1f) {
    val isValid: Boolean get() = ID_PATTERN.matches(id) && intensity.isFinite() && intensity >= 0f && intensity <= 1f

    companion object {
        const val BUILTIN_PREFIX = "builtin:"
        const val LUT_PREFIX = "lut:"
        private val ID_PATTERN = Regex("^(builtin|lut):[A-Za-z0-9_-]{1,64}$")

        fun builtin(name: String, intensity: Float = 1f) = FilterChoice(BUILTIN_PREFIX + name, intensity)

        fun lut(id: String, intensity: Float = 1f) = FilterChoice(LUT_PREFIX + id, intensity)
    }
}

/** Everything that changes a picture's colour; the default changes nothing. */
@Serializable
data class ColorGrade(
    val adjustments: Adjustments = Adjustments(),
    val hsl: Map<HslBand, HslShift> = emptyMap(),
    val curves: ToneCurves = ToneCurves(),
    val filter: FilterChoice? = null,
) {
    /** Renders exactly as the original; a look mixed in at 0% counts as none. */
    val isIdentity: Boolean
        get() = adjustments.isIdentity && hsl.values.all { it.isIdentity } && curves.isIdentity &&
            (filter == null || filter.intensity == 0f)

    val isValid: Boolean
        get() = adjustments.isValid && hsl.values.all { it.isValid } && curves.isValid && (filter?.isValid ?: true)

    /** This with [band] shifted by [shift]; a shift that changes nothing removes the band. */
    fun withHsl(band: HslBand, shift: HslShift): ColorGrade =
        copy(hsl = if (shift.isIdentity) hsl - band else hsl + (band to shift))
}
