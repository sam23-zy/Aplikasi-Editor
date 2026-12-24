package com.frameflow.studio.core.model

import kotlinx.serialization.Serializable

/**
 * Words shown over the picture from [startUs] for [durationUs]: a title on a TEXT track or a cue on
 * the CAPTIONS track. A cue uses only its id, times and text; its look comes from the track's
 * [CaptionStyle].
 */
@Serializable
data class TextClip(
    val id: String,
    val startUs: Long,
    val durationUs: Long,
    val text: String,
    val style: TextStyle = TextStyle(),
    val placement: LayerPlacement = LayerPlacement(),
    val animation: TextAnimation = TextAnimation(),
    /** A title's motion, in time since its start. A caption cue has none. */
    val keyframes: List<Keyframe> = emptyList(),
) {
    val endUs: Long get() = startUs + durationUs

    /**
     * Whether this item may sit on a track of [kind]: its times, length, look and motion are in
     * range, and a caption cue has no keyframes.
     */
    fun isValidFor(kind: TrackKind): Boolean {
        val maxCharacters = when (kind) {
            TrackKind.TEXT -> MAX_TEXT
            TrackKind.CAPTIONS -> MAX_CUE_TEXT
            else -> return false
        }
        return startUs >= 0 &&
            durationUs in MIN_CLIP_US..MAX_ITEM_US &&
            text.codePointCount(0, text.length) <= maxCharacters &&
            style.isValid &&
            placement.isValid &&
            animation.isValid &&
            keyframes.areValidKeyframes &&
            (kind != TrackKind.CAPTIONS || keyframes.isEmpty())
    }

    companion object {
        /** Characters a title may hold, counted as code points. */
        const val MAX_TEXT = 500

        /** Characters a caption cue may hold, counted as code points. */
        const val MAX_CUE_TEXT = 300

        /** A new title's length. */
        const val DEFAULT_US = 3_000_000L

        /** A new caption cue's length. */
        const val CAPTION_DEFAULT_US = 2_000_000L

        /** A new cue is never shorter than this; with less room before the next cue, Add is unavailable. */
        const val CAPTION_MIN_ADD_US = 500_000L
    }
}

@Serializable
enum class TextAlignment { START, CENTER, END }

/**
 * How words look. Sizes are fractions of the frame's shorter side; widths, blur, distance, radius
 * and padding are fractions of the text size. Colours are ARGB; a background of 0 draws none.
 */
@Serializable
data class TextStyle(
    val fontId: String = SANS,
    val size: Float = 0.07f,
    val colorArgb: Int = 0xFFFFFFFF.toInt(),
    val bold: Boolean = true,
    val italic: Boolean = false,
    val align: TextAlignment = TextAlignment.CENTER,
    /** In ems, added between letters. */
    val letterSpacing: Float = 0f,
    /** Added to single line spacing. */
    val lineSpacing: Float = 0f,
    val outlineArgb: Int = 0xFF000000.toInt(),
    val outlineWidth: Float = 0f,
    val shadowArgb: Int = 0x99000000.toInt(),
    val shadowBlur: Float = 0.08f,
    val shadowDistance: Float = 0.04f,
    val backgroundArgb: Int = 0,
    val backgroundRadius: Float = 0.25f,
    val backgroundPadding: Float = 0.25f,
) {
    val isValid: Boolean
        get() = FONT_ID.matches(fontId) &&
            size.within(0.02f, 0.4f) &&
            letterSpacing.within(-0.1f, 0.5f) &&
            lineSpacing.within(-0.3f, 1f) &&
            outlineWidth.within(0f, 0.3f) &&
            shadowBlur.within(0f, 0.5f) &&
            shadowDistance.within(0f, 0.5f) &&
            backgroundRadius.within(0f, 1f) &&
            backgroundPadding.within(0f, 1f)

    companion object {
        const val SANS = "system:sans"

        /** The phone's own typefaces, offered as `system:<name>`. */
        val SYSTEM_FONTS = listOf("sans", "medium", "black", "condensed", "light", "serif", "mono", "casual", "script")

        /** The id of an imported font. */
        fun font(id: String) = "font:$id"

        /** The id of a font bundled with the app. */
        fun builtin(id: String) = "builtin:$id"

        private val FONT_ID = Regex(
            "^(system:(sans|medium|black|condensed|light|serif|mono|casual|script)|font:[A-Za-z0-9_-]{1,64}|builtin:[a-z0-9-]{1,32})$",
        )

        /** New captions: Sans, bold, white, 5.5% of the shorter side, with a black outline. */
        val CAPTION_DEFAULT = TextStyle(size = 0.055f, outlineWidth = 0.12f, shadowArgb = 0)
    }
}

@Serializable
enum class TextEnter { NONE, FADE, SLIDE_UP, SLIDE_DOWN, SLIDE_LEFT, SLIDE_RIGHT, POP, ZOOM, TYPEWRITER }

@Serializable
enum class TextExit { NONE, FADE, SLIDE_UP, SLIDE_DOWN, SLIDE_LEFT, SLIDE_RIGHT, POP, ZOOM }

@Serializable
enum class TextLoop { NONE, PULSE, WIGGLE, FLOAT, BLINK }

/** How a text comes in, goes out and moves while it shows. */
@Serializable
data class TextAnimation(
    val enter: TextEnter = TextEnter.NONE,
    val enterUs: Long = 500_000,
    val exit: TextExit = TextExit.NONE,
    val exitUs: Long = 500_000,
    val loop: TextLoop = TextLoop.NONE,
) {
    val isValid: Boolean get() = enterUs in MIN_US..MAX_US && exitUs in MIN_US..MAX_US

    companion object {
        const val MIN_US = 100_000L
        const val MAX_US = 2_000_000L
    }
}

/**
 * Where a layer sits in the frame: its centre as fractions of the frame, its scale (1 is its fitted
 * size), its clockwise turn in degrees and its opacity.
 */
@Serializable
data class LayerPlacement(
    val centerX: Float = 0.5f,
    val centerY: Float = 0.5f,
    val scale: Float = 1f,
    val rotationDegrees: Float = 0f,
    val opacity: Float = 1f,
) {
    val isValid: Boolean
        get() = centerX.within(MIN_CENTER, MAX_CENTER) &&
            centerY.within(MIN_CENTER, MAX_CENTER) &&
            scale.within(MIN_SCALE, MAX_SCALE) &&
            rotationDegrees.within(-MAX_ROTATION, MAX_ROTATION) &&
            opacity.within(0f, 1f)

    /** Each value brought into its range; one that is not a number goes back to its default. */
    fun clamped(): LayerPlacement {
        val defaults = LayerPlacement()
        return LayerPlacement(
            centerX = centerX.clampedOr(MIN_CENTER, MAX_CENTER, defaults.centerX),
            centerY = centerY.clampedOr(MIN_CENTER, MAX_CENTER, defaults.centerY),
            scale = scale.clampedOr(MIN_SCALE, MAX_SCALE, defaults.scale),
            rotationDegrees = rotationDegrees.clampedOr(-MAX_ROTATION, MAX_ROTATION, defaults.rotationDegrees),
            opacity = opacity.clampedOr(0f, 1f, defaults.opacity),
        )
    }

    companion object {
        const val MIN_CENTER = -0.5f
        const val MAX_CENTER = 1.5f
        const val MIN_SCALE = 0.05f
        const val MAX_SCALE = 10f
        const val MAX_ROTATION = 720f
    }
}

@Serializable
enum class CaptionPosition { TOP, MIDDLE, BOTTOM }

/** How far from its edge a caption sits by default, as a fraction of the frame height. */
val CaptionPosition.defaultOffset: Float get() = if (this == CaptionPosition.MIDDLE) 0f else 0.08f

/** The look of every cue on the CAPTIONS track: [offset] moves them from [position], in frame heights. */
@Serializable
data class CaptionStyle(
    val style: TextStyle = TextStyle.CAPTION_DEFAULT,
    val position: CaptionPosition = CaptionPosition.BOTTOM,
    val offset: Float = 0.08f,
) {
    val isValid: Boolean get() = style.isValid && offset.within(-MAX_OFFSET, MAX_OFFSET)

    companion object {
        const val MAX_OFFSET = 0.3f
    }
}

private fun Float.within(low: Float, high: Float): Boolean = isFinite() && this in low..high

private fun Float.clampedOr(low: Float, high: Float, fallback: Float): Float = if (isNaN()) fallback else coerceIn(low, high)
