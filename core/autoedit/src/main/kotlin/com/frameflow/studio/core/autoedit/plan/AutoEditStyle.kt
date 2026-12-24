package com.frameflow.studio.core.autoedit.plan

import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.model.EffectKind
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.TextAlignment
import com.frameflow.studio.core.model.TextAnimation
import com.frameflow.studio.core.model.TextEnter
import com.frameflow.studio.core.model.TextExit
import com.frameflow.studio.core.model.TextLoop
import com.frameflow.studio.core.model.TextStyle
import com.frameflow.studio.core.model.TransitionKind
import com.frameflow.studio.core.model.TransitionKind.BLUR
import com.frameflow.studio.core.model.TransitionKind.CIRCLE
import com.frameflow.studio.core.model.TransitionKind.DIP_BLACK
import com.frameflow.studio.core.model.TransitionKind.DIP_WHITE
import com.frameflow.studio.core.model.TransitionKind.DISSOLVE
import com.frameflow.studio.core.model.TransitionKind.GLITCH
import com.frameflow.studio.core.model.TransitionKind.PUSH_DOWN
import com.frameflow.studio.core.model.TransitionKind.PUSH_LEFT
import com.frameflow.studio.core.model.TransitionKind.PUSH_RIGHT
import com.frameflow.studio.core.model.TransitionKind.PUSH_UP
import com.frameflow.studio.core.model.TransitionKind.SLIDE_LEFT
import com.frameflow.studio.core.model.TransitionKind.SLIDE_UP
import com.frameflow.studio.core.model.TransitionKind.SPIN
import com.frameflow.studio.core.model.TransitionKind.WIPE_LEFT
import com.frameflow.studio.core.model.TransitionKind.WIPE_RIGHT
import com.frameflow.studio.core.model.TransitionKind.ZOOM_IN
import kotlinx.serialization.Serializable

/** A style's effect: [kind] at [strength] (0..1), on every clip or only on accents. */
data class StyleEffect(val kind: EffectKind, val strength: Float, val accentsOnly: Boolean)

/** How a style's title looks: Phase 4's text engine, with the phone's own fonts. */
data class TitleLook(val style: TextStyle, val placement: LayerPlacement, val animation: TextAnimation)

private const val S = 1_000_000L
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
 * The eleven Auto Edit styles, with the values of design §6.1: the clip length runs aim for,
 * beats per cut, how often a cut becomes a transition and from which kinds, the look, the effect,
 * how much motion and sound the footage should have, the default track and clip sound, the Auto
 * length cap and the title's look.
 */
@Serializable
enum class AutoEditStyle(
    val clipUs: Long,
    val beatsPerCut: List<Int>,
    val transitionChance: Float,
    val downbeatsOnly: Boolean,
    val palette: List<TransitionKind>,
    val transitionUs: Long,
    val look: String,
    val lookStrength: Float,
    val effect: StyleEffect?,
    val motionTarget: Float,
    val soundWeight: Float,
    val defaultTrack: MusicTrack,
    val originalSound: Boolean,
    val autoCapUs: Long,
    val title: TitleLook,
    val slowMotion: Boolean = false,
    val stillPhotos: Boolean = false,
) {
    CINEMATIC(
        clipUs = 3_500 * MS, beatsPerCut = listOf(4, 8), transitionChance = 0.5f, downbeatsOnly = false,
        palette = listOf(DISSOLVE, DIP_BLACK, BLUR), transitionUs = 800 * MS,
        look = "teal_orange", lookStrength = 0.6f, effect = StyleEffect(EffectKind.FILM, 0.25f, accentsOnly = false),
        motionTarget = 0.35f, soundWeight = 0.05f, defaultTrack = MusicTrack.WIDE_HORIZONS, originalSound = false,
        autoCapUs = 60 * S,
        title = title("serif", 0.075f, 0.5f, TextEnter.FADE, TextExit.FADE, 800 * MS, 800 * MS, bold = false, letterSpacing = 0.15f),
        slowMotion = true,
    ),
    TRAVEL(
        clipUs = 2_500 * MS, beatsPerCut = listOf(4), transitionChance = 0.6f, downbeatsOnly = false,
        palette = listOf(SLIDE_LEFT, PUSH_LEFT, ZOOM_IN, WIPE_LEFT), transitionUs = 400 * MS,
        look = "vivid", lookStrength = 0.5f, effect = null,
        motionTarget = 0.5f, soundWeight = 0.05f, defaultTrack = MusicTrack.OPEN_ROAD, originalSound = false,
        autoCapUs = 45 * S,
        title = title("condensed", 0.09f, 0.78f, TextEnter.SLIDE_UP, TextExit.FADE, letterSpacing = 0.05f),
    ),
    GAMING(
        clipUs = 1_200 * MS, beatsPerCut = listOf(2), transitionChance = 0.6f, downbeatsOnly = false,
        palette = listOf(GLITCH, ZOOM_IN, SPIN, PUSH_UP), transitionUs = 250 * MS,
        look = "vivid", lookStrength = 0.6f, effect = StyleEffect(EffectKind.GLITCH, 0.35f, accentsOnly = true),
        motionTarget = 0.8f, soundWeight = 0.3f, defaultTrack = MusicTrack.NEON_RUSH, originalSound = true,
        autoCapUs = 30 * S,
        title = title(
            "black", 0.1f, 0.5f, TextEnter.POP, TextExit.ZOOM, 300 * MS, 300 * MS,
            outlineArgb = 0xFF7A2BFF.toInt(), outlineWidth = 0.08f,
        ),
    ),
    LIFESTYLE(
        clipUs = 2_000 * MS, beatsPerCut = listOf(4), transitionChance = 0.5f, downbeatsOnly = false,
        palette = listOf(DISSOLVE, SLIDE_UP, PUSH_LEFT), transitionUs = 400 * MS,
        look = "warm", lookStrength = 0.45f, effect = StyleEffect(EffectKind.GLOW, 0.2f, accentsOnly = false),
        motionTarget = 0.45f, soundWeight = 0.05f, defaultTrack = MusicTrack.GOLDEN_HOUR, originalSound = false,
        autoCapUs = 45 * S,
        title = title("medium", 0.07f, 0.8f, TextEnter.FADE, TextExit.FADE, bold = false, letterSpacing = 0.08f),
    ),
    BIRTHDAY(
        clipUs = 2_500 * MS, beatsPerCut = listOf(4), transitionChance = 0.6f, downbeatsOnly = false,
        palette = listOf(ZOOM_IN, CIRCLE, SPIN, DIP_WHITE), transitionUs = 400 * MS,
        look = "vivid", lookStrength = 0.4f, effect = StyleEffect(EffectKind.LIGHT_LEAK, 0.3f, accentsOnly = true),
        motionTarget = 0.6f, soundWeight = 0.25f, defaultTrack = MusicTrack.PARTY_LIGHTS, originalSound = true,
        autoCapUs = 45 * S,
        title = title(
            "casual", 0.1f, 0.45f, TextEnter.POP, TextExit.POP, 400 * MS, 400 * MS,
            color = 0xFFFFD54F.toInt(), outlineWidth = 0.06f, loop = TextLoop.PULSE,
        ),
    ),
    MEMORIES(
        clipUs = 3_500 * MS, beatsPerCut = listOf(8), transitionChance = 0.8f, downbeatsOnly = false,
        palette = listOf(DISSOLVE, DIP_WHITE, BLUR), transitionUs = 1_000 * MS,
        look = "vintage", lookStrength = 0.55f, effect = StyleEffect(EffectKind.FILM, 0.3f, accentsOnly = false),
        motionTarget = 0.35f, soundWeight = 0.05f, defaultTrack = MusicTrack.PAPER_MEMORIES, originalSound = false,
        autoCapUs = 60 * S,
        title = title("script", 0.09f, 0.75f, TextEnter.FADE, TextExit.FADE, 1_000 * MS, 1_000 * MS, bold = false),
    ),
    SOCIAL_MEDIA(
        clipUs = 1_500 * MS, beatsPerCut = listOf(2), transitionChance = 0.5f, downbeatsOnly = false,
        palette = listOf(PUSH_UP, ZOOM_IN, SLIDE_LEFT, SPIN), transitionUs = 300 * MS,
        look = "vivid", lookStrength = 0.45f, effect = null,
        motionTarget = 0.6f, soundWeight = 0.15f, defaultTrack = MusicTrack.FEED_LOOP, originalSound = true,
        autoCapUs = 30 * S,
        title = title("black", 0.085f, 0.25f, TextEnter.POP, TextExit.FADE, 300 * MS, 300 * MS, backgroundArgb = 0xCC000000.toInt()),
    ),
    PROFESSIONAL(
        clipUs = 3_000 * MS, beatsPerCut = listOf(4), transitionChance = 0.4f, downbeatsOnly = false,
        palette = listOf(DISSOLVE, WIPE_LEFT, PUSH_LEFT), transitionUs = 500 * MS,
        look = "matte", lookStrength = 0.3f, effect = null,
        motionTarget = 0.3f, soundWeight = 0.05f, defaultTrack = MusicTrack.CLEAR_PATH, originalSound = true,
        autoCapUs = 45 * S,
        title = title("medium", 0.06f, 0.82f, TextEnter.SLIDE_RIGHT, TextExit.FADE, letterSpacing = 0.04f),
    ),
    FAST_MONTAGE(
        clipUs = 800 * MS, beatsPerCut = listOf(1), transitionChance = 0.25f, downbeatsOnly = false,
        palette = listOf(ZOOM_IN, PUSH_LEFT, GLITCH, WIPE_RIGHT), transitionUs = 150 * MS,
        look = "vivid", lookStrength = 0.5f, effect = StyleEffect(EffectKind.SHAKE, 0.3f, accentsOnly = true),
        motionTarget = 0.85f, soundWeight = 0.05f, defaultTrack = MusicTrack.QUICK_CUTS, originalSound = false,
        autoCapUs = 30 * S,
        title = title("condensed", 0.11f, 0.5f, TextEnter.ZOOM, TextExit.ZOOM, 250 * MS, 250 * MS, italic = true),
    ),
    MINIMAL(
        clipUs = 3_000 * MS, beatsPerCut = listOf(4), transitionChance = 0.2f, downbeatsOnly = false,
        palette = listOf(DISSOLVE), transitionUs = 500 * MS,
        look = "matte", lookStrength = 0.25f, effect = null,
        motionTarget = 0.2f, soundWeight = 0.05f, defaultTrack = MusicTrack.STILL_WATER, originalSound = false,
        autoCapUs = 60 * S,
        title = title("light", 0.055f, 0.5f, TextEnter.FADE, TextExit.FADE, 700 * MS, 700 * MS, bold = false, letterSpacing = 0.2f),
        stillPhotos = true,
    ),
    MUSIC_SYNC(
        clipUs = 500 * MS, beatsPerCut = listOf(2, 1), transitionChance = 0.4f, downbeatsOnly = true,
        palette = listOf(PUSH_LEFT, PUSH_RIGHT, PUSH_UP, PUSH_DOWN, ZOOM_IN, GLITCH), transitionUs = 200 * MS,
        look = "vivid", lookStrength = 0.4f, effect = null,
        motionTarget = 0.7f, soundWeight = 0.05f, defaultTrack = MusicTrack.PULSE_DRIVE, originalSound = false,
        autoCapUs = 30 * S,
        title = title("black", 0.09f, 0.5f, TextEnter.POP, TextExit.FADE, 200 * MS, 300 * MS, loop = TextLoop.PULSE),
    ),
}
