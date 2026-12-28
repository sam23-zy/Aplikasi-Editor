package com.frameflow.studio.core.testing

import com.frameflow.studio.core.ai.cloud.CloudOutcome
import com.frameflow.studio.core.ai.cloud.CloudOutput
import com.frameflow.studio.core.ai.cloud.CloudWork
import com.frameflow.studio.core.ai.cloud.generate.ImageMaker
import com.frameflow.studio.core.model.ai.ImageAspect
import com.frameflow.studio.core.model.ai.ImageStyle
import kotlinx.coroutines.CompletableDeferred

/** One picture [FakeImageMaker] was asked for. */
data class ImageCall(val prompt: String, val aspect: ImageAspect, val negative: String?, val style: ImageStyle?)

/**
 * Answers each request with a 64 × 64 PNG written through the job, or with [outcome] when it is
 * set. While [gate] is set, it waits for it first.
 */
class FakeImageMaker : ImageMaker {
    var outcome: CloudOutcome<CloudOutput>? = null
    var gate: CompletableDeferred<Unit>? = null
    val calls = mutableListOf<ImageCall>()

    override suspend fun make(prompt: String, aspect: ImageAspect, negative: String?, style: ImageStyle?, work: CloudWork): CloudOutcome<CloudOutput> {
        calls += ImageCall(prompt, aspect, negative, style)
        gate?.await()
        outcome?.let { return it }
        val file = work.newFile("png")
        TestPng.write(file, SIDE, SIDE)
        return CloudOutcome.Ok(CloudOutput.FileResult(file, "image/png"))
    }

    private companion object {
        const val SIDE = 64
    }
}
