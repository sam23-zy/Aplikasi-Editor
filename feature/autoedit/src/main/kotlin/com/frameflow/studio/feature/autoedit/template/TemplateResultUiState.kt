package com.frameflow.studio.feature.autoedit.template

import com.frameflow.studio.core.autoedit.plan.MusicChoice
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.feature.autoedit.AutoEditStage
import com.frameflow.studio.feature.autoedit.MusicStatus

/**
 * Slot [slot] of the template as filled. [number] counts the clips the person fills from 1, or the
 * template's own cards from 1. [uri] is the picture to show, null for a slot none of the media can
 * fill; [atUs] is where in a video its footage starts. A card cannot be [replaceable].
 */
internal data class SlotThumb(
    val slot: Int,
    val number: Int,
    val uri: String?,
    val isVideo: Boolean,
    val atUs: Long,
    val replaceable: Boolean,
)

/** One of the template's texts: its own words, and what the person put in their place. */
internal data class TextEntry(val placeholder: String, val value: String)

/**
 * The template result screen. [music] is the person's choice (the template's track to begin with,
 * [templateTrackId]); [scale] one of the builder's scales, with the length each would give in
 * [scaleLengthsUs]. [durationUs], [clipCount] and [leftOut] are the edit's; [replacing] the slots
 * whose new media is being looked at. [missing] says the template itself is gone.
 */
internal data class TemplateResultUiState(
    val stage: AutoEditStage,
    val name: String = "",
    val frame: AspectRatio = AspectRatio.Portrait9x16,
    val slots: List<SlotThumb> = emptyList(),
    val texts: List<TextEntry> = emptyList(),
    val music: MusicChoice = MusicChoice.None,
    val musicName: String? = null,
    val templateTrackId: String? = null,
    val musicStatus: MusicStatus = MusicStatus.NONE,
    val scale: Float = 1f,
    val scaleLengthsUs: List<Long> = emptyList(),
    val durationUs: Long = 0,
    val clipCount: Int = 0,
    val leftOut: Int = 0,
    val isPlaying: Boolean = false,
    val positionUs: Long = 0,
    val saving: Boolean = false,
    val replacing: Set<Int> = emptySet(),
    val missing: Boolean = false,
)

/** What the template result screen tells the person. */
internal enum class TemplateMessage { MUSIC_FAILED, SAVE_FAILED, CANNOT_USE, TOO_SHORT_FOR_SLOT, MISSING }

internal sealed interface TemplateResultEffect {
    /** Opens the gallery for one item for slot [slot]; it comes back through `onSlotPicked`. */
    data class PickForSlot(val slot: Int) : TemplateResultEffect

    /** Opens the music picker; its song comes back through `onMusicPicked`. */
    data object PickMusic : TemplateResultEffect

    data class OpenEditor(val projectId: String) : TemplateResultEffect

    data class OpenExport(val projectId: String) : TemplateResultEffect

    data class ShowMessage(val message: TemplateMessage) : TemplateResultEffect
}
