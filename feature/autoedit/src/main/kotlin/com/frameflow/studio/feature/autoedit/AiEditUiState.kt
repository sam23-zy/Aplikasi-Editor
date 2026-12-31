package com.frameflow.studio.feature.autoedit

import com.frameflow.studio.core.ai.autoedit.AutoEditEngines
import com.frameflow.studio.core.ai.autoedit.RunFailure
import com.frameflow.studio.core.ai.autoedit.RunStage
import com.frameflow.studio.core.ai.autoedit.UsedEngine
import com.frameflow.studio.core.autoedit.ai.EditChoices
import com.frameflow.studio.core.autoedit.ai.EditEngine
import com.frameflow.studio.core.autoedit.plan.AutoEditStyle
import com.frameflow.studio.core.autoedit.plan.MusicChoice
import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.MediaKind

/** Where AI Auto Edit is (design §4.2 to §4.6). */
sealed interface AiEditStage {
    /** [done] of the [total] picked items have been read; unreadable ones count as done. */
    data class Looking(val done: Int, val total: Int) : AiEditStage

    /** None of the picked items could be read. */
    data object NothingReadable : AiEditStage

    /** The person chooses what the AI makes. */
    data object Setup : AiEditStage

    /** The AI is at [step]; [sent] once the request's last byte has gone to Google, which then counts it. */
    data class Working(val step: WorkStep, val sent: Boolean) : AiEditStage

    data object Result : AiEditStage

    data class Failed(val failure: RunFailure) : AiEditStage

    /** The app closed while the AI was working, before it answered. */
    data object Interrupted : AiEditStage
}

/** What the Working screen shows. */
sealed interface WorkStep {
    /** The run's own stage, with its real counts. */
    data class Run(val stage: RunStage) : WorkStep

    /** The answer is being checked and built into the edit. */
    data object Building : WorkStep
}

/**
 * What the result holds (design §4.5): its length, how many moments from how many clips, which AI
 * made it, the AI's one-sentence summary, and the style, look and music it uses. [musicTitle] is
 * null when the edit has no music, as when the music [musicFailed] to be made; [askedUs] is the
 * chosen length when the edit came out at least a second shorter.
 */
data class ResultSummary(
    val durationUs: Long,
    val moments: Int,
    val clipsUsed: Int,
    val engine: UsedEngine,
    val summary: String,
    val style: AutoEditStyle,
    val look: String?,
    val musicTitle: String?,
    val unusedClips: Int,
    val askedUs: Long?,
    val withoutSound: Boolean,
    val musicFailed: Boolean,
)

/** A picked clip as Setup shows it: a small picture of [uri], turned by [rotationDegrees] if a photo. */
data class ClipThumbnail(val uri: String, val kind: MediaKind, val rotationDegrees: Int)

/**
 * The AI Auto Edit screen. [itemCount] and [totalUs] are the readable picks and their footage;
 * [engine] is the AI a Make would use (the person's choice while it can be used, else the
 * default), null when there is none. [resultAspect] and [resultMusic] are what the result uses.
 * [thumbnails] are the first of the readable clips, at most [AiEditUiState.THUMBNAILS].
 */
data class AiEditUiState(
    val stage: AiEditStage,
    val itemCount: Int = 0,
    val totalUs: Long = 0,
    val unreadable: Int = 0,
    val thumbnails: List<ClipThumbnail> = emptyList(),
    val choices: EditChoices = EditChoices(),
    val engine: EditEngine? = null,
    val engines: AutoEditEngines? = null,
    val musicStatus: MusicStatus = MusicStatus.NONE,
    /** The consent dialog is open. */
    val asking: Boolean = false,
    /** "Stop the AI edit?" is open. */
    val confirmingLeave: Boolean = false,
    /** Try again set the result aside: Back to your edit shows it again, as it was. */
    val keptEdit: Boolean = false,
    /** "Discard this edit?" is open. */
    val confirmingDiscard: Boolean = false,
    val result: ResultSummary? = null,
    val resultAspect: AspectChoice? = null,
    val resultMusic: MusicChoice? = null,
    val positionUs: Long = 0,
    val durationUs: Long = 0,
    val playing: Boolean = false,
    val saving: Boolean = false,
) {
    /** No AI can make the edit: no Gemini key, and no Gemini Nano on this phone. */
    val needsAi: Boolean get() = engines?.any == false

    companion object {
        /** How many of the clips Setup shows as pictures. */
        const val THUMBNAILS = 5
    }
}

/** What the screen is asked to do once. */
sealed interface AiEditEffect {
    data class OpenEditor(val projectId: String) : AiEditEffect

    /** Opens the editor with the project's export screen on top. */
    data class OpenExport(val projectId: String) : AiEditEffect

    /** Opens the music picker to hand a song from the phone back. */
    data object PickMusic : AiEditEffect

    /** Leaves the screen. */
    data object Leave : AiEditEffect

    data class ShowMessage(val message: AiEditMessage) : AiEditEffect
}

enum class AiEditMessage {
    /** The music could not be made or read. */
    MUSIC_FAILED,

    /** The project could not be saved. */
    SAVE_FAILED,

    /** The run was stopped after its request had gone to Google, which still counts it. */
    STOPPED_AFTER_SENDING,
}
