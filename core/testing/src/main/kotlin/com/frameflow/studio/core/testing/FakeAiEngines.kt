package com.frameflow.studio.core.testing

import com.frameflow.studio.core.ai.engine.AiEngines
import com.frameflow.studio.core.ai.engine.EngineStatus
import com.frameflow.studio.core.ai.engine.UnavailableReason
import com.frameflow.studio.core.model.ai.AiEngine
import com.frameflow.studio.core.model.ai.EngineState
import kotlinx.coroutines.CompletableDeferred

/**
 * Every engine ready unless [states] says otherwise, except Gemini Nano, which most phones lack and
 * which is unavailable until a test sets it; [checks] counts the checks. While [gate] is set, a
 * check waits.
 */
class FakeAiEngines : AiEngines {
    val states: MutableMap<AiEngine, EngineStatus> = AiEngine.entries.associateWithTo(mutableMapOf()) {
        if (it == AiEngine.GEMINI_NANO) EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.NOT_SUPPORTED) else EngineStatus(EngineState.READY)
    }
    var gate: CompletableDeferred<Unit>? = null
    var checks = 0

    override suspend fun states(): Map<AiEngine, EngineStatus> {
        checks++
        gate?.await()
        return states.toMap()
    }
}
