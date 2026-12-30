package com.frameflow.studio.core.ai.engine

import android.os.Build
import android.os.SystemClock
import android.util.Log
import com.frameflow.studio.core.ai.nano.NanoMemory
import com.frameflow.studio.core.ai.nano.NanoModel
import com.frameflow.studio.core.ai.nano.nanoStatus
import com.frameflow.studio.core.model.ai.AiEngine
import com.frameflow.studio.core.model.ai.EngineState
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first

/**
 * What the phone's engines can do now, asked of each one, all at once: the Play services models
 * for subjects and faces, the speech model's languages, the text-to-speech engine's offline voices,
 * and Gemini Nano, unless it has refused a picture here. A check that fails says the engine is not
 * there. Each check is logged as it starts and with what it found and how long it took (tag
 * FfEngines), so one that never ends is named.
 */
class DefaultAiEngines @Inject constructor(
    private val installer: EngineInstaller,
    private val listener: SpeechListener,
    private val voices: VoiceMaker,
    private val nano: NanoModel,
    private val memory: NanoMemory,
) : AiEngines {

    override suspend fun states(): Map<AiEngine, EngineStatus> = coroutineScope {
        AiEngine.entries
            .map { engine -> async { engine to checked(engine) { status(engine) } } }
            .awaitAll()
            .toMap()
    }

    private suspend fun status(engine: AiEngine): EngineStatus = when (engine) {
        AiEngine.ANALYSIS -> EngineStatus(EngineState.READY)
        AiEngine.SUBJECTS, AiEngine.FACES -> installer.status(engine)
        AiEngine.SPEECH -> speech()
        AiEngine.VOICES -> voices()
        AiEngine.GEMINI_NANO -> nano()
    }

    /** Gemini Nano as AICore has it; one that refused a picture can't make an edit, so it is not there. */
    private suspend fun nano(): EngineStatus =
        if (memory.refusesPictures.first()) EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.NOT_SUPPORTED) else nanoStatus(nano.status())

    /** The best of the languages offered: one ready beats one downloading, which beats one to download. */
    private suspend fun speech(): EngineStatus {
        if (Build.VERSION.SDK_INT < SPEECH_MIN_SDK) return EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.ANDROID_TOO_OLD)
        val best = listener.languages().minByOrNull { SPEECH_ORDER.indexOf(it.state) }?.state
        return if (best == null || best == EngineState.UNAVAILABLE) {
            EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.NOT_SUPPORTED)
        } else {
            EngineStatus(best)
        }
    }

    /** Ready with an offline voice; the engine is shut again after the look, as nothing else is using it for this. */
    private suspend fun voices(): EngineStatus = try {
        if (voices.voices().voices.isNotEmpty()) EngineStatus(EngineState.READY) else EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.NO_OFFLINE_VOICE)
    } finally {
        voices.release()
    }

    private suspend fun checked(engine: AiEngine, check: suspend () -> EngineStatus): EngineStatus {
        val started = SystemClock.elapsedRealtime()
        Log.i(TAG, "checking $engine")
        val status = try {
            check()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "$engine could not be checked", e)
            EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.NOT_SUPPORTED)
        }
        Log.i(TAG, "$engine: ${status.state}${status.reason?.let { " ($it)" }.orEmpty()} in ${SystemClock.elapsedRealtime() - started} ms")
        return status
    }

    private companion object {
        const val TAG = "FfEngines"

        /** Android 12, which on-device speech recognition needs. */
        const val SPEECH_MIN_SDK = Build.VERSION_CODES.S
        val SPEECH_ORDER = listOf(EngineState.READY, EngineState.DOWNLOADING, EngineState.DOWNLOADABLE, EngineState.UNAVAILABLE)
    }
}
