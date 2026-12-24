package com.frameflow.studio.core.ai.engine

import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ai.EngineState

/** A language speech recognition can listen to, and whether its model is on the phone. */
data class SpeechLanguage(val tag: String, val state: EngineState)

/** A word heard, timed on the project's timeline (or the file's, for a transcript). */
data class HeardWord(val text: String, val startUs: Long, val endUs: Long)

/** Turns speech into words, on the phone. */
interface SpeechListener {
    suspend fun languages(): List<SpeechLanguage>

    /** Downloads the model for [languageTag], reporting the share downloaded; the state after. */
    suspend fun download(languageTag: String, onProgress: (Float) -> Unit): EngineState

    /** The words spoken in [document]'s clips and recordings, on its timeline. */
    suspend fun captions(projectId: String, document: ProjectDocument, languageTag: String, onProgress: (AiProgress) -> Unit): HeardResult

    /** The words spoken in the sound or video at [uri]. */
    suspend fun transcribe(uri: String, languageTag: String, onProgress: (AiProgress) -> Unit): HeardResult
}

sealed interface HeardResult {
    /** [words] in time order, over [lengthUs] of sound. */
    data class Heard(val words: List<HeardWord>, val lengthUs: Long) : HeardResult

    data object NoSpeech : HeardResult

    /** More than an hour of speech to listen to. */
    data object TooLong : HeardResult

    data class Failed(val failure: AiFailure) : HeardResult
}
