package com.frameflow.studio.core.model

import kotlinx.serialization.Serializable
import kotlin.math.roundToLong

/** Where a built-in template is listed. A template the person saved has none. */
@Serializable
enum class TemplateCategory { TRENDING, CINEMATIC, GAMING, TRAVEL, SOCIAL, BUSINESS, PHOTOGRAPHY, BIRTHDAY, SLIDESHOW, INTRO_OUTRO }

/** What a slot would rather show, when the picked media allows. */
@Serializable
enum class MediaHint { ANY, PREFER_VIDEO, PREFER_PHOTO }

/** How a photo in a slot moves. */
@Serializable
enum class SlotMotion { NONE, ZOOM_IN, ZOOM_OUT, PAN_LEFT, PAN_RIGHT }

/** A transition into a slot, lasting [beats], centred on the cut. */
@Serializable
data class TemplateTransition(val kind: TransitionKind, val beats: Float)

/**
 * One clip of a template, lasting [beats] at speed 1 of the template's tempo. [placement] null
 * fills the frame; [art] is an `ff-bg:` card the template shows instead of the person's media.
 */
@Serializable
data class TemplateSlot(
    val beats: Float,
    val transition: TemplateTransition? = null,
    val speed: Float = 1f,
    val grade: ColorGrade = ColorGrade(),
    val effects: List<EffectChoice> = emptyList(),
    val motion: SlotMotion = SlotMotion.NONE,
    val placement: LayerPlacement? = null,
    val hint: MediaHint = MediaHint.ANY,
    val art: String? = null,
)

/** Words over the picture from [startBeat] for [beats], on text lane [lane]. [text] is a placeholder the person can change. */
@Serializable
data class TemplateText(
    val startBeat: Float,
    val beats: Float,
    val text: String,
    val style: TextStyle = TextStyle(),
    val animation: TextAnimation = TextAnimation(),
    val placement: LayerPlacement = LayerPlacement(),
    val lane: Int = 0,
)

/** A sticker, shape or frame of the app's own over the picture from [startBeat] for [beats]. */
@Serializable
data class TemplateOverlay(
    val uri: String,
    val startBeat: Float,
    val beats: Float,
    val placement: LayerPlacement = DEFAULT_OVERLAY_PLACEMENT,
    val effects: List<EffectChoice> = emptyList(),
)

/** A track of the app's music library, from bar [startBar]. */
@Serializable
data class TemplateMusic(val trackId: String, val startBar: Int = 0)

/** A built-in sound at [beat]. */
@Serializable
data class TemplateSound(val soundId: String, val beat: Float, val volume: Float = 1f)

/** A poster's gradient, top to bottom, as ARGB. */
@Serializable
data class TemplateColors(val top: Long, val bottom: Long)

/**
 * A recipe for an edit, in beats of [tempoBpm]: slots the person's media fills, texts, the app's
 * own stickers, shapes and frames, its music and its sounds. Filling it times every beat to the
 * chosen music.
 */
@Serializable
data class Template(
    val version: Int = VERSION,
    val id: String,
    val name: String,
    val category: TemplateCategory? = null,
    val aspect: AspectRatio,
    val tempoBpm: Float,
    val slots: List<TemplateSlot>,
    val texts: List<TemplateText> = emptyList(),
    val overlays: List<TemplateOverlay> = emptyList(),
    val music: TemplateMusic? = null,
    val sounds: List<TemplateSound> = emptyList(),
    val colors: TemplateColors = TemplateColors(0xFF2A2A33, 0xFF0E0E12),
    val canvasArgb: Long = 0xFF000000,
) {
    /** The slots the person's photos and videos fill: those without a card. */
    val mediaSlots: Int get() = slots.count { it.art == null }

    /** The template's length in beats. */
    val beats: Float get() = slots.sumOf { it.beats.toDouble() }.toFloat()

    /** The template's length at [bpm]. */
    fun lengthUs(bpm: Double = tempoBpm.toDouble()): Long = (beats * 60_000_000.0 / bpm).roundToLong()

    companion object {
        const val VERSION = 1
        const val MAX_SLOTS = 16
        const val MAX_TEXTS = 24
        const val MAX_OVERLAYS = 20
        const val MAX_SOUNDS = 32
        const val MAX_NAME = 60
        const val MIN_BPM = 40f
        const val MAX_BPM = 240f
        const val MAX_SLOT_BEATS = 64f
        const val MIN_TRANSITION_BEATS = 0.25f
        const val MAX_TRANSITION_BEATS = 4f

        /** A text lasts at least this many beats. */
        const val MIN_TEXT_BEATS = 0.25f
    }
}
