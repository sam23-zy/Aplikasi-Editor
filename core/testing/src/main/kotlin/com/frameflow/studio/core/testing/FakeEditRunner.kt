package com.frameflow.studio.core.testing

import com.frameflow.studio.core.ai.autoedit.EditRunner
import com.frameflow.studio.core.ai.autoedit.RunFailure
import com.frameflow.studio.core.ai.autoedit.RunRequest
import com.frameflow.studio.core.ai.autoedit.RunResult
import com.frameflow.studio.core.ai.autoedit.RunStage
import kotlinx.coroutines.CompletableDeferred

/**
 * Records each [RunRequest] in [requests], tells the run each of [stages] in order (calling
 * [afterEach] after each, so a test can see what every stage showed), then waits on [hold] while it
 * is set, so a test can cancel mid-run, and gives back [result].
 */
class FakeEditRunner : EditRunner {
    val requests = mutableListOf<RunRequest>()
    var stages: List<RunStage> = emptyList()
    var result: RunResult = RunResult.Failed(RunFailure.Unusable)
    var hold: CompletableDeferred<Unit>? = null
    var afterEach: (RunStage) -> Unit = {}

    override suspend fun run(request: RunRequest, onStage: (RunStage) -> Unit): RunResult {
        requests += request
        stages.forEach { stage ->
            onStage(stage)
            afterEach(stage)
        }
        hold?.await()
        return result
    }
}
