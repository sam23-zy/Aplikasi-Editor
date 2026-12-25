package com.frameflow.studio.core.testing

import com.frameflow.studio.core.ai.cloud.CloudListener
import com.frameflow.studio.core.ai.cloud.CloudOutcome
import com.frameflow.studio.core.ai.engine.AiProgress
import com.frameflow.studio.core.ai.engine.HeardResult
import com.frameflow.studio.core.model.ProjectDocument

/**
 * Gives [outcome]; [calls] lists "captions:<project>:<language>" and "transcribe:<uri>:<language>".
 * While [gate] is set, it reports [gateProgress] and waits.
 */
class FakeCloudListener(var outcome: CloudOutcome<HeardResult> = CloudOutcome.Ok(HeardResult.NoSpeech)) : CloudListener {
    var gate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
    var gateProgress: AiProgress = AiProgress.Working(0.5f)
    val calls = mutableListOf<String>()

    override suspend fun captions(projectId: String, document: ProjectDocument, language: String?, onProgress: (AiProgress) -> Unit): CloudOutcome<HeardResult> {
        calls += "captions:$projectId:$language"
        return pause(onProgress)
    }

    override suspend fun transcribe(uri: String, language: String?, onProgress: (AiProgress) -> Unit): CloudOutcome<HeardResult> {
        calls += "transcribe:$uri:$language"
        return pause(onProgress)
    }

    private suspend fun pause(onProgress: (AiProgress) -> Unit): CloudOutcome<HeardResult> {
        onProgress(AiProgress.Working(0f))
        gate?.let {
            onProgress(gateProgress)
            it.await()
        }
        return outcome
    }
}
