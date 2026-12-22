package com.frameflow.studio.core.media.audio

import java.io.File
import kotlin.math.log10
import kotlin.math.sqrt
import kotlinx.coroutines.flow.StateFlow

/** Records the voice from the microphone into a file. */
interface VoiceRecorder {
    /** Whether the phone has a noise suppressor to offer. */
    val canReduceNoise: Boolean

    /**
     * Starts recording into [output], an MPEG-4 AAC file, with the noise suppressor when
     * [reduceNoise] and the phone has one.
     *
     * @throws RecordingException when the microphone cannot be opened or [output] cannot be written;
     *     nothing is left at [output] then.
     */
    fun start(output: File, reduceNoise: Boolean): RecordingSession
}

/** A recording in progress. */
interface RecordingSession {
    /** How loud the microphone is now, 0..1. */
    val level: StateFlow<Float>

    /** How much has been recorded. */
    val elapsedUs: StateFlow<Long>

    /** Why the recording ended, once it has: asked to, at the limit, or a failure of the microphone. */
    val ended: StateFlow<RecordingEnd?>

    /**
     * Ends the recording (if it has not ended by itself) and finishes the file: what was recorded,
     * or null when nothing was, leaving no file.
     */
    suspend fun stop(): RecordedAudio?

    /** Ends the recording and deletes the file. */
    fun cancel()
}

data class RecordedAudio(val file: File, val durationUs: Long)

enum class RecordingEnd { STOPPED, LIMIT_REACHED, FAILED }

class RecordingException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** The loudness of a block of sound for a meter: its RMS level from −60 to 0 dBFS as 0..1. */
object LevelMeter {
    private const val FLOOR_DB = -60.0

    fun levelOf(pcm: ShortArray, count: Int): Float {
        if (count <= 0) return 0f
        var squares = 0.0
        for (i in 0 until count) {
            val sample = pcm[i] / 32_767.0
            squares += sample * sample
        }
        val rms = sqrt(squares / count)
        if (rms == 0.0) return 0f
        return ((20 * log10(rms) - FLOOR_DB) / -FLOOR_DB).coerceIn(0.0, 1.0).toFloat()
    }
}
