package com.frameflow.studio.core.ai.autoedit

import com.frameflow.studio.core.ai.nano.NanoError
import com.frameflow.studio.core.autoedit.ai.EditChoices
import com.frameflow.studio.core.autoedit.ai.EditClip
import com.frameflow.studio.core.autoedit.ai.EditEngine
import com.frameflow.studio.core.autoedit.ai.PersonMusic
import com.frameflow.studio.core.model.ai.CloudError
import kotlinx.serialization.Serializable

/** Where an Auto Edit run has got to, as the Working screen shows it (design §4.4). */
sealed interface RunStage {
    /** Writing the clips' pictures and sound: [done] of [total] pictures and sound tracks tried. */
    data class Preparing(val done: Int, val total: Int) : RunStage

    /** Downloading Gemini Nano first, [progress] from 0 to 1. */
    data class Downloading(val progress: Float) : RunStage

    /** Sending the request to Gemini: [sent] of [total] bytes. */
    data class Sending(val sent: Long, val total: Long) : RunStage

    /** Gemini Nano looking at the pictures: [done] of [total]. */
    data class Looking(val done: Int, val total: Int) : RunStage

    /** Waiting for the AI's edit, since [sinceMillis] by the app's clock. */
    data class Thinking(val sinceMillis: Long) : RunStage
}

/** Which AI made an edit: Gemini, with its model's display name, or Gemini Nano, with no [model]. */
@Serializable
data class UsedEngine(val engine: EditEngine, val model: String?)

/** Why a run gave no answer. */
sealed interface RunFailure {
    /**
     * Gemini refused or failed, or the phone could not prepare the run: [CloudError.Unreadable]
     * when not one picture could be written, [CloudError.NoSpace] when the run's files could not.
     */
    data class Cloud(val error: CloudError) : RunFailure

    /** Gemini Nano is not on this phone, could not be downloaded, or could not make the edit. */
    data class Nano(val error: NanoError) : RunFailure

    /** The AI answered with nothing that can be used, such as an answer cut short. */
    data object Unusable : RunFailure
}

/** How a run ended. */
sealed interface RunResult {
    /** The AI's answer [text], saved in the cache as [answerFile], from [engine]. */
    data class Answer(val text: String, val answerFile: String, val engine: UsedEngine) : RunResult

    data class Failed(val failure: RunFailure) : RunResult
}

/**
 * One run: the [clips] and the person's [choices], the [engine] to ask, the person's own music
 * when they chose it, and the summary of the edit being tried again ([previous]).
 */
data class RunRequest(
    val clips: List<EditClip>,
    val choices: EditChoices,
    val engine: EditEngine,
    val personMusic: PersonMusic?,
    val previous: String?,
)

/** Makes one AI edit: prepares the pictures (and sound), asks the AI, and keeps its answer. */
interface EditRunner {
    /**
     * Runs [request], telling [onStage] where it has got to; [onStage] may be called on another
     * thread (OkHttp's, while the request is sent). A cancelled run stops at once. The run's
     * pictures and sound are deleted however it ends.
     */
    suspend fun run(request: RunRequest, onStage: (RunStage) -> Unit): RunResult
}
