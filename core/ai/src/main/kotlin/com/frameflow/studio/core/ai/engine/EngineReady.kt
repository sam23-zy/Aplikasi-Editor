package com.frameflow.studio.core.ai.engine

import com.frameflow.studio.core.model.ai.AiEngine
import com.frameflow.studio.core.model.ai.EngineState

/**
 * Why [engine] cannot run, after downloading it when it is missing (reported as
 * [AiProgress.Downloading]); null when it is ready.
 */
internal suspend fun EngineInstaller.failureBeforeRun(engine: AiEngine, onProgress: (AiProgress) -> Unit): AiFailure? {
    var status = status(engine)
    if (status.state == EngineState.DOWNLOADABLE || status.state == EngineState.DOWNLOADING) {
        onProgress(AiProgress.Downloading(0f))
        status = install(engine) { onProgress(AiProgress.Downloading(it.coerceIn(0f, 1f))) }
    }
    return when (status.state) {
        EngineState.READY -> null
        EngineState.UNAVAILABLE -> AiFailure.ENGINE_UNAVAILABLE
        EngineState.DOWNLOADABLE, EngineState.DOWNLOADING -> AiFailure.DOWNLOAD_FAILED
    }
}
