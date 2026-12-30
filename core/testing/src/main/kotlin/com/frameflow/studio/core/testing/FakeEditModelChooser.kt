package com.frameflow.studio.core.testing

import com.frameflow.studio.core.ai.cloud.CloudOutcome
import com.frameflow.studio.core.ai.cloud.EditModelChooser
import com.frameflow.studio.core.ai.cloud.GeminiEditModelStore
import com.frameflow.studio.core.ai.cloud.GeminiModel
import com.frameflow.studio.core.model.ai.CloudError

/**
 * Answers [list] with [listed], saved into [store] when there is one, as Gemini's own chooser
 * does, and [current] with [current]. [lists] counts the lists read.
 */
class FakeEditModelChooser(private val store: GeminiEditModelStore? = null) : EditModelChooser {
    var listed: CloudOutcome<List<GeminiModel>> = CloudOutcome.Ok(emptyList())
    var current: CloudOutcome<GeminiModel> = CloudOutcome.Failed(CloudError.UnexpectedAnswer)
    var lists = 0
        private set

    override suspend fun current(): CloudOutcome<GeminiModel> = current

    override suspend fun list(): CloudOutcome<List<GeminiModel>> {
        lists++
        return listed.also { if (it is CloudOutcome.Ok) store?.save(it.value) }
    }
}
