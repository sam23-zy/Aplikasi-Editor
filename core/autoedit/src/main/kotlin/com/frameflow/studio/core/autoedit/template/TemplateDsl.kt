package com.frameflow.studio.core.autoedit.template

import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.model.Adjustments
import com.frameflow.studio.core.model.ArtSizes
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.EffectChoice
import com.frameflow.studio.core.model.EffectKind
import com.frameflow.studio.core.model.FilterChoice
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.MediaHint
import com.frameflow.studio.core.model.OwnedMedia
import com.frameflow.studio.core.model.SlotMotion
import com.frameflow.studio.core.model.Template
import com.frameflow.studio.core.model.TemplateCategory
import com.frameflow.studio.core.model.TemplateColors
import com.frameflow.studio.core.model.TemplateMusic
import com.frameflow.studio.core.model.TemplateOverlay
import com.frameflow.studio.core.model.TemplateSlot
import com.frameflow.studio.core.model.TemplateSound
import com.frameflow.studio.core.model.TemplateText
import com.frameflow.studio.core.model.TemplateTransition
import com.frameflow.studio.core.model.TextAnimation
import com.frameflow.studio.core.model.TextEnter
import com.frameflow.studio.core.model.TextExit
import com.frameflow.studio.core.model.TextLoop
import com.frameflow.studio.core.model.TextStyle
import com.frameflow.studio.core.model.TransitionKind

// Small builders that keep the thirty templates in TemplateLibrary short. Every value they give is
// an ordinary model value: a template written with them is checked like any other.

internal val TALL = AspectRatio.Portrait9x16
internal val WIDE = AspectRatio.Landscape16x9
internal val FOUR_FIVE = AspectRatio.Portrait4x5

internal const val WHITE = 0xFFFFFFFF.toInt()
internal const val INK = 0xFF1E1D26.toInt()
internal const val YELLOW = 0xFFFFD23F.toInt()
internal const val PINK = 0xFFFF8FC7.toInt()
internal const val CREAM = 0xFFFFE6A8.toInt()

/** The fonts the templates title with: the app's own, and a few of the phone's. */
internal object Fonts {
    val BEBAS = TextStyle.builtin("bebas")
    val ANTON = TextStyle.builtin("anton")
    val ARCHIVO_BLACK = TextStyle.builtin("archivo-black")
    val ABRIL = TextStyle.builtin("abril")
    val PACIFICO = TextStyle.builtin("pacifico")
    val GREAT_VIBES = TextStyle.builtin("great-vibes")
    val BANGERS = TextStyle.builtin("bangers")
    val PRESS_START = TextStyle.builtin("press-start")
    val AUDIOWIDE = TextStyle.builtin("audiowide")
    val MONOTON = TextStyle.builtin("monoton")
    const val SERIF = "system:serif"
    const val MONO = "system:mono"
    const val MEDIUM = "system:medium"
    const val LIGHT = "system:light"
    const val BLACK = "system:black"
}

/** The canvas each category uses: Cinematic, Business, Slideshow and the intros 16:9, Photography 4:5, the rest 9:16. */
internal fun aspectOf(category: TemplateCategory): AspectRatio = when (category) {
    TemplateCategory.CINEMATIC, TemplateCategory.BUSINESS, TemplateCategory.SLIDESHOW, TemplateCategory.INTRO_OUTRO -> WIDE
    TemplateCategory.PHOTOGRAPHY -> FOUR_FIVE
    else -> TALL
}

/** A template of [category] set to [track] from its first bar, at the track's tempo. */
internal fun template(
    id: String,
    name: String,
    category: TemplateCategory,
    track: MusicTrack,
    colors: TemplateColors,
    slots: List<TemplateSlot>,
    texts: List<TemplateText> = emptyList(),
    overlays: List<TemplateOverlay> = emptyList(),
    sounds: List<TemplateSound> = emptyList(),
): Template = Template(
    id = id,
    name = name,
    category = category,
    aspect = aspectOf(category),
    tempoBpm = track.bpm.toFloat(),
    slots = slots,
    texts = texts,
    overlays = overlays,
    music = TemplateMusic(track.id),
    sounds = sounds,
    colors = colors,
)

/** [count] slots of [each] beats. */
internal fun beats(count: Int, each: Float): List<Float> = List(count) { each }

/**
 * A slot for each of [lengths], all with [grade], [effects] and [hint]. Slot i after the first
 * comes in with [transition] (i) and its photos move by [motion] (i); [vary] changes any slot
 * afterwards.
 */
internal fun slots(
    lengths: List<Float>,
    grade: ColorGrade = ColorGrade(),
    effects: List<EffectChoice> = emptyList(),
    hint: MediaHint = MediaHint.ANY,
    transition: (Int) -> TemplateTransition? = { null },
    motion: (Int) -> SlotMotion = { SlotMotion.NONE },
    vary: (Int, TemplateSlot) -> TemplateSlot = { _, slot -> slot },
): List<TemplateSlot> = lengths.mapIndexed { index, length ->
    val slot = TemplateSlot(
        beats = length,
        transition = if (index == 0) null else transition(index),
        grade = grade,
        effects = effects,
        motion = motion(index),
        hint = hint,
    )
    vary(index, slot)
}

internal fun cut(kind: TransitionKind, beats: Float) = TemplateTransition(kind, beats)

internal fun fx(kind: EffectKind, intensity: Float) = EffectChoice(kind, intensity)

/** One of the app's looks mixed in at [amount], over [adjustments]. */
internal fun look(name: String, amount: Float, adjustments: Adjustments = Adjustments()) =
    ColorGrade(adjustments = adjustments, filter = FilterChoice.builtin(name, amount))

/**
 * Lettering in [font] at [size] of the short side. The app's display fonts are drawn in their
 * own weight, so they are not made bold. [glow] lights the letters with a soft halo of that
 * colour; [shadow] false draws them flat, for ink on paper.
 */
internal fun style(
    font: String,
    size: Float,
    color: Int = WHITE,
    bold: Boolean = !font.startsWith("builtin:"),
    italic: Boolean = false,
    spacing: Float = 0f,
    outline: Int = 0,
    glow: Int = 0,
    shadow: Boolean = true,
    background: Int = 0,
): TextStyle = TextStyle(
    fontId = font,
    size = size,
    colorArgb = color,
    bold = bold,
    italic = italic,
    letterSpacing = spacing,
    outlineArgb = if (outline != 0) outline else 0xFF000000.toInt(),
    outlineWidth = if (outline != 0) 0.1f else 0f,
    shadowArgb = when {
        glow != 0 -> glow
        shadow -> 0x99000000.toInt()
        else -> 0
    },
    shadowBlur = if (glow != 0) 0.22f else 0.08f,
    shadowDistance = if (glow != 0) 0f else 0.04f,
    backgroundArgb = background,
)

/** [text] from [at] for [beats], at height [y] on [lane]. */
internal fun words(
    text: String,
    at: Float,
    beats: Float,
    style: TextStyle,
    enter: TextEnter = TextEnter.FADE,
    exit: TextExit = TextExit.FADE,
    loop: TextLoop = TextLoop.NONE,
    enterMs: Long = 500,
    exitMs: Long = 400,
    y: Float = 0.5f,
    lane: Int = 0,
): TemplateText = TemplateText(
    startBeat = at,
    beats = beats,
    text = text,
    style = style,
    animation = TextAnimation(enter = enter, enterUs = enterMs * 1_000, exit = exit, exitUs = exitMs * 1_000, loop = loop),
    placement = LayerPlacement(centerY = y),
    lane = lane,
)

/** One of the app's stickers, centred at ([x], [y]) at [scale] of the picture's fit. */
internal fun sticker(id: String, at: Float, beats: Float, x: Float, y: Float, scale: Float, rotation: Float = 0f) =
    TemplateOverlay(
        uri = OwnedMedia.stickerUri(id),
        startBeat = at,
        beats = beats,
        placement = LayerPlacement(centerX = x, centerY = y, scale = scale, rotationDegrees = rotation),
    )

/** One of the app's frames, drawn for [aspect] and covering the whole picture. */
internal fun frame(id: String, aspect: AspectRatio, at: Float, beats: Float): TemplateOverlay {
    val size = ArtSizes.forAspect(aspect)
    return TemplateOverlay(OwnedMedia.frameUri(id, size.width, size.height), at, beats, LayerPlacement())
}

/** A colour or gradient card of the app's, drawn for [aspect], for a slot's [TemplateSlot.art]. */
internal fun card(id: String, aspect: AspectRatio): String {
    val size = ArtSizes.forAspect(aspect)
    return OwnedMedia.backgroundUri(id, size.width, size.height)
}

internal fun sound(id: String, beat: Float, volume: Float = 1f) = TemplateSound(id, beat, volume)
