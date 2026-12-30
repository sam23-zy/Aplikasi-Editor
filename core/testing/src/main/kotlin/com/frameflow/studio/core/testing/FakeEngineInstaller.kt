package com.frameflow.studio.core.testing

import com.frameflow.studio.core.ai.engine.EngineInstaller
import com.frameflow.studio.core.ai.engine.EngineStatus
import com.frameflow.studio.core.ai.engine.UnavailableReason
import com.frameflow.studio.core.model.ai.AiEngine
import com.frameflow.studio.core.model.ai.EngineState
import kotlinx.coroutines.CompletableDeferred

/**
 * Holds a status per engine in [statuses] (ready unless set, except Gemini Nano, unavailable unless
 * set); an install records the engine in [installs], reports half, then sets it to [installResult].
 * While [gate] is set, an install reports half and waits.
 */
class FakeEngineInstaller : EngineInstaller {
    val statuses: MutableMap<AiEngine, EngineStatus> = mutableMapOf()
    var installResult = EngineStatus(EngineState.READY)
    var gate: CompletableDeferred<Unit>? = null
    val installs = mutableListOf<AiEngine>()

    override suspend fun status(engine: AiEngine): EngineStatus = statuses[engine]
        ?: if (engine == AiEngine.GEMINI_NANO) EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.NOT_SUPPORTED) else EngineStatus(EngineState.READY)

    override suspend fun install(engine: AiEngine, onProgress: (Float) -> Unit): EngineStatus {
        installs += engine
        onProgress(0f)
        gate?.let {
            onProgress(0.5f)
            it.await()
        }
        onProgress(1f)
        statuses[engine] = installResult
        return installResult
    }
}
