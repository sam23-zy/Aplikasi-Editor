package com.frameflow.studio.core.ai.engine

import com.frameflow.studio.core.model.MediaAsset
import java.io.File

/** Words to speak, with the voice and how fast and high to speak them. */
data class VoiceRequest(val text: String, val voiceId: String, val speed: Float = 1f, val pitch: Float = 1f) {
    /** Some words, no more than [MAX_TEXT] characters, at a speed and pitch in range. */
    val isValid: Boolean
        get() = text.isNotBlank() && text.trim().length <= MAX_TEXT &&
            speed.isFinite() && speed in MIN_RATE..MAX_RATE &&
            pitch.isFinite() && pitch in MIN_RATE..MAX_RATE

    companion object {
        const val MAX_TEXT = 2000
        const val MIN_RATE = 0.5f
        const val MAX_RATE = 2f
    }
}

/** A voice that works without the internet. */
data class OfflineVoice(val id: String, val languageTag: String, val displayName: String)

/** The phone's text-to-speech engine, by name, and its offline voices. */
data class VoiceList(val engineName: String?, val voices: List<OfflineVoice>)

/** Speaks with the phone's offline voices. */
interface VoiceMaker {
    suspend fun voices(): VoiceList

    /** Speaks [request] aloud; returns when it ends or is stopped. */
    suspend fun speak(request: VoiceRequest)

    fun stop()

    /** Writes [request] as a voiceover file among [projectId]'s files. */
    suspend fun voiceover(projectId: String, request: VoiceRequest): VoiceResult

    /** Writes [request] as a WAV file at [target]. */
    suspend fun toFile(request: VoiceRequest, target: File): Boolean

    /** Shuts the engine down; the next call starts it again. */
    fun release()
}

sealed interface VoiceResult {
    data class Made(val asset: MediaAsset) : VoiceResult

    data class Failed(val failure: AiFailure) : VoiceResult
}
