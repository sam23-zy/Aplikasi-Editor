package com.frameflow.studio.core.ai.nano

import com.frameflow.studio.core.ai.engine.EngineStatus
import com.frameflow.studio.core.ai.engine.UnavailableReason
import com.frameflow.studio.core.model.ai.EngineState

/** Why Gemini Nano could not do what was asked, as the person is told. */
enum class NanoError {
    /** AICore is busy, or holds this app back for now (its battery quota, or use in the background): try again later. */
    BUSY,

    /** This one request failed. */
    FAILED,

    /** The model could not be downloaded; it can be tried again. */
    DOWNLOAD_FAILED,

    /** This phone's Gemini Nano does not read pictures, so it can't see the clips. */
    REFUSES_PICTURES,

    /** Gemini Nano is not on this phone, or needs a system update first. */
    NOT_AVAILABLE,
}

/** What Gemini Nano answered: its [text], [cutShort] when it ran out of output tokens; or why it failed. */
sealed interface NanoReply {
    data class Text(val text: String, val cutShort: Boolean) : NanoReply

    data class Failed(val error: NanoError) : NanoReply
}

/** Gemini Nano on this phone, run by AICore. Nothing it is given leaves the phone. */
interface NanoModel {
    suspend fun status(): EngineState

    /** Downloads the model with the API's own progress (0–1); null once it is ready. */
    suspend fun download(onProgress: (Float) -> Unit): NanoError?

    /** How many tokens a request may hold, or null when the model can't say. */
    suspend fun tokenLimit(): Int?

    /** How many tokens [prompt] takes, or null when the model can't count it. */
    suspend fun countTokens(prompt: String): Int?

    /** One picture, described with at most 64 output tokens. */
    suspend fun describe(jpeg: ByteArray, prompt: String): NanoReply

    /** The plan, with at most 256 output tokens (P4). */
    suspend fun plan(prompt: String): NanoReply
}

/** Gemini Nano's [state] as an engine's status, which says why when it is unavailable. */
internal fun nanoStatus(state: EngineState): EngineStatus =
    if (state == EngineState.UNAVAILABLE) EngineStatus(state, UnavailableReason.NOT_SUPPORTED) else EngineStatus(state)
