package com.frameflow.studio.core.testing

import com.frameflow.studio.core.ai.cloud.CloudJobRecord
import com.frameflow.studio.core.ai.cloud.CloudOutcome
import com.frameflow.studio.core.ai.cloud.CloudOutput
import com.frameflow.studio.core.ai.cloud.CloudWork
import com.frameflow.studio.core.ai.cloud.VeoModel
import com.frameflow.studio.core.ai.cloud.generate.VideoMaker
import com.frameflow.studio.core.model.ai.VideoAspect
import kotlinx.coroutines.CompletableDeferred

/** One video [FakeVideoMaker] was asked for. */
data class VideoCall(val model: String, val prompt: String, val photoUri: String?, val aspect: VideoAspect, val seconds: Int)

/**
 * Lists [models]; answers each video with a few bytes standing for an MP4, written through the
 * job once the operation is remembered, or with [outcome] when it is set. While [gate] is set, it
 * waits for it first.
 */
class FakeVideoMaker : VideoMaker {
    var models: CloudOutcome<List<VeoModel>> = CloudOutcome.Ok(listOf(FAST, NEWEST))
    var outcome: CloudOutcome<CloudOutput>? = null
    var gate: CompletableDeferred<Unit>? = null
    val calls = mutableListOf<VideoCall>()
    val resumed = mutableListOf<String>()
    var modelReads = 0

    override suspend fun models(): CloudOutcome<List<VeoModel>> {
        modelReads++
        return models
    }

    override suspend fun make(model: String, prompt: String, photoUri: String?, aspect: VideoAspect, seconds: Int, work: CloudWork): CloudOutcome<CloudOutput> {
        calls += VideoCall(model, prompt, photoUri, aspect, seconds)
        work.remember("$model/operations/op${calls.size}", model)
        return finish(work)
    }

    override suspend fun resume(work: CloudWork, record: CloudJobRecord): CloudOutcome<CloudOutput> {
        resumed += record.operation.orEmpty()
        return finish(work)
    }

    private suspend fun finish(work: CloudWork): CloudOutcome<CloudOutput> {
        gate?.await()
        outcome?.let { return it }
        val file = work.newFile("mp4")
        file.writeBytes(byteArrayOf(0, 0, 0, 0x18, 0x66, 0x74, 0x79, 0x70))
        return CloudOutcome.Ok(CloudOutput.FileResult(file, "video/mp4"))
    }

    companion object {
        val NEWEST = VeoModel("models/veo-3.1-generate-preview", "Veo 3.1")
        val FAST = VeoModel("models/veo-3.1-fast-generate-preview", "Veo 3.1 Fast")
    }
}
