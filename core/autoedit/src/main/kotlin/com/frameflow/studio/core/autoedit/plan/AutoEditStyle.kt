package com.frameflow.studio.core.autoedit.plan

import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.TextAlignment
import com.frameflow.studio.core.model.TextAnimation
import com.frameflow.studio.core.model.TextEnter
import com.frameflow.studio.core.model.TextExit
import com.frameflow.studio.core.model.TextLoop
import com.frameflow.studio.core.model.TextStyle
import kotlinx.serialization.Serializable

/** How a style's title looks: Phase 4's text engine, with the phone's own fonts. */
data class TitleLook(val style: TextStyle, val placement: LayerPlacement, val animation: TextAnimation)

private const val MS = 1_000L

private fun title(
    font: String,
    size: Float,
    centerY: Float,
    enter: TextEnter,
    exit: TextExit,
    enterUs: Long = 500 * MS,
    exitUs: Long = 500 * MS,
    bold: Boolean = true,
    italic: Boolean = false,
    color: Int = WHITE,
    letterSpacing: Float = 0f,
    outlineArgb: Int = 0xFF000000.toInt(),
    outlineWidth: Float = 0f,
    backgroundArgb: Int = 0,
    loop: TextLoop = TextLoop.NONE,
) = TitleLook(
    style = TextStyle(
        fontId = "system:$font",
        size = size,
        colorArgb = color,
        bold = bold,
        italic = italic,
        align = TextAlignment.CENTER,
        letterSpacing = letterSpacing,
        outlineArgb = outlineArgb,
        outlineWidth = outlineWidth,
        backgroundArgb = backgroundArgb,
    ),
    placement = LayerPlacement(centerX = 0.5f, centerY = centerY),
    animation = TextAnimation(enter = enter, enterUs = enterUs, exit = exit, exitUs = exitUs, loop = loop),
)

private const val WHITE = 0xFFFFFFFF.toInt()

/**
 * The eleven Auto Edit styles. The AI reads a style as an instruction; each keeps the track it
 * suggests and the look of its title.
 */
@Serializable
enum class AutoEditStyle(val defaultTrack: MusicTrack, val title: TitleLook) {
    CINEMATIC(
        defaultTrack = MusicTrack.WIDE_HORIZONS,
        title = title("serif", 0.075f, 0.5f, TextEnter.FADE, TextExit.FADE, 800 * MS, 800 * MS, bold = false, letterSpacing = 0.15f),
    ),
    TRAVEL(
        defaultTrack = MusicTrack.OPEN_ROAD,
        title = title("condensed", 0.09f, 0.78f, TextEnter.SLIDE_UP, TextExit.FADE, letterSpacing = 0.05f),
    ),
    GAMING(
        defaultTrack = MusicTrack.NEON_RUSH,
        title = title(
            "black", 0.1f, 0.5f, TextEnter.POP, TextExit.ZOOM, 300 * MS, 300 * MS,
            outlineArgb = 0xFF7A2BFF.toInt(), outlineWidth = 0.08f,
        ),
    ),
    LIFESTYLE(
        defaultTrack = MusicTrack.GOLDEN_HOUR,
        title = title("medium", 0.07f, 0.8f, TextEnter.FADE, TextExit.FADE, bold = false, letterSpacing = 0.08f),
    ),
    BIRTHDAY(
        defaultTrack = MusicTrack.PARTY_LIGHTS,
        title = title(
            "casual", 0.1f, 0.45f, TextEnter.POP, TextExit.POP, 400 * MS, 400 * MS,
            color = 0xFFFFD54F.toInt(), outlineWidth = 0.06f, loop = TextLoop.PULSE,
        ),
    ),
    MEMORIES(
        defaultTrack = MusicTrack.PAPER_MEMORIES,
        title = title("script", 0.09f, 0.75f, TextEnter.FADE, TextExit.FADE, 1_000 * MS, 1_000 * MS, bold = false),
    ),
    SOCIAL_MEDIA(
        defaultTrack = MusicTrack.FEED_LOOP,
        title = title("black", 0.085f, 0.25f, TextEnter.POP, TextExit.FADE, 300 * MS, 300 * MS, backgroundArgb = 0xCC000000.toInt()),
    ),
    PROFESSIONAL(
        defaultTrack = MusicTrack.CLEAR_PATH,
        title = title("medium", 0.06f, 0.82f, TextEnter.SLIDE_RIGHT, TextExit.FADE, letterSpacing = 0.04f),
    ),
    FAST_MONTAGE(
        defaultTrack = MusicTrack.QUICK_CUTS,
        title = title("condensed", 0.11f, 0.5f, TextEnter.ZOOM, TextExit.ZOOM, 250 * MS, 250 * MS, italic = true),
    ),
    MINIMAL(
        defaultTrack = MusicTrack.STILL_WATER,
        title = title("light", 0.055f, 0.5f, TextEnter.FADE, TextExit.FADE, 700 * MS, 700 * MS, bold = false, letterSpacing = 0.2f),
    ),
    MUSIC_SYNC(
        defaultTrack = MusicTrack.PULSE_DRIVE,
        title = title("black", 0.09f, 0.5f, TextEnter.POP, TextExit.FADE, 200 * MS, 300 * MS, loop = TextLoop.PULSE),
    ),
}
