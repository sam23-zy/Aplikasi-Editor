package com.frameflow.studio.feature.autoedit

import com.frameflow.studio.core.autoedit.plan.AutoEditOptions
import com.frameflow.studio.core.autoedit.plan.MusicChoice
import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.AspectRatio

/** Where Auto Edit is: looking through the picked media, ready with a plan, or with nothing usable. */
sealed interface AutoEditStage {
    /** [done] of the [total] picked items have been looked through; unreadable ones count as done. */
    data class Looking(val done: Int, val total: Int) : AutoEditStage

    data object Ready : AutoEditStage

    /** None of the picked items can be used: none could be read, or every video is too short. */
    data object NothingReadable : AutoEditStage
}

/** How the edit's music is coming along. */
enum class MusicStatus {
    /** The edit has no music. */
    NONE,

    /** A library track is being rendered on the phone. */
    PREPARING,

    /** A song from the phone is being read for its beat. */
    FINDING_BEAT,
    READY,

    /** The music could not be made or read: the edit goes on without it. */
    FAILED,
}

/** What the plan holds: its length, its clips, how many picked items it leaves out, and its frame's shape. */
data class PlanSummary(val durationUs: Long, val clips: Int, val leftOut: Int, val frame: AspectRatio = AspectRatio.Landscape16x9)

/**
 * The Auto Edit screen. [music], [aspect] and [originalSound] are what the edit really uses: the
 * person's choice, or the style's; [originalSound] is on when music failed, as the clips are then
 * the only sound. [durationUs] is the plan's length; [positionUs] and [isPlaying] are the preview's.
 */
data class AutoEditUiState(
    val stage: AutoEditStage,
    val options: AutoEditOptions,
    val music: MusicChoice,
    val musicName: String?,
    val aspect: AspectChoice,
    val originalSound: Boolean,
    val musicStatus: MusicStatus = MusicStatus.NONE,
    val summary: PlanSummary? = null,
    val weakBeat: Boolean = false,
    val isPlaying: Boolean = false,
    val positionUs: Long = 0,
    val durationUs: Long = 0,
    val saving: Boolean = false,
)

/** What the screen is asked to do once. */
sealed interface AutoEditEffect {
    data class OpenEditor(val projectId: String) : AutoEditEffect

    /** Opens the editor with the project's export screen on top. */
    data class OpenExport(val projectId: String) : AutoEditEffect

    /** Opens the music picker to hand a song from the phone back. */
    data object PickMusic : AutoEditEffect

    data class ShowMessage(val message: AutoEditMessage) : AutoEditEffect
}

enum class AutoEditMessage {
    /** The music could not be made or read, so the edit has none. */
    MUSIC_FAILED,

    /** The project could not be saved. */
    SAVE_FAILED,
}
