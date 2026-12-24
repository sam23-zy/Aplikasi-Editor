package com.frameflow.studio.core.ai.engine

import com.frameflow.studio.core.model.ai.AiEngine
import com.frameflow.studio.core.model.ai.EngineState

/** Why an engine cannot run on this phone. */
enum class UnavailableReason { PLAY_SERVICES_MISSING, ANDROID_TOO_OLD, NO_OFFLINE_VOICE, NOT_SUPPORTED }

/** Whether an engine can run, and if it cannot, why. */
data class EngineStatus(val state: EngineState, val reason: UnavailableReason? = null)

/**
 * Installs the models that Google Play services downloads when they are first needed: those for
 * [AiEngine.SUBJECTS] and [AiEngine.FACES].
 */
interface EngineInstaller {
    suspend fun status(engine: AiEngine): EngineStatus

    /**
     * Downloads [engine]'s model, reporting the share downloaded; returns at once when it is there
     * already. Throws CancellationException when cancelled.
     */
    suspend fun install(engine: AiEngine, onProgress: (Float) -> Unit): EngineStatus
}

/** The state of every on-phone engine. */
interface AiEngines {
    /** An entry for every [AiEngine]; [AiEngine.ANALYSIS] is always ready. */
    suspend fun states(): Map<AiEngine, EngineStatus>
}
