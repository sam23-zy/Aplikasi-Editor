package com.frameflow.studio.core.testing

import com.frameflow.studio.core.ai.cloud.CloudJobKind
import com.frameflow.studio.core.ai.cloud.CloudOutcome
import com.frameflow.studio.core.ai.cloud.CloudOutput
import com.frameflow.studio.core.ai.cloud.CloudWork
import com.frameflow.studio.core.ai.cloud.photo.BrushStroke
import com.frameflow.studio.core.ai.cloud.photo.PhotoCloud
import com.frameflow.studio.core.model.MediaAsset
import kotlinx.coroutines.CompletableDeferred

/** One request [FakePhotoCloud] was given. */
data class PhotoCall(
    val kind: CloudJobKind,
    val projectId: String,
    val photo: MediaAsset,
    val strokes: List<BrushStroke> = emptyList(),
    val factor: Int? = null,
    val description: String? = null,
)

/**
 * Answers each request with a one-colour PNG of [resultWidth] × [resultHeight] (the photo's upright
 * size when null) written through the job, or with [outcome] when it is set. While [gate] is set,
 * it waits for it first.
 */
class FakePhotoCloud(var resultWidth: Int? = null, var resultHeight: Int? = null) : PhotoCloud {
    var outcome: CloudOutcome<CloudOutput>? = null
    var gate: CompletableDeferred<Unit>? = null
    val calls = mutableListOf<PhotoCall>()

    override suspend fun erase(projectId: String, photo: MediaAsset, strokes: List<BrushStroke>, work: CloudWork): CloudOutcome<CloudOutput> =
        answer(PhotoCall(CloudJobKind.ERASE, projectId, photo, strokes = strokes), work)

    override suspend fun upscale(projectId: String, photo: MediaAsset, factor: Int, work: CloudWork): CloudOutcome<CloudOutput> =
        answer(PhotoCall(CloudJobKind.UPSCALE, projectId, photo, factor = factor), work)

    override suspend fun enhance(projectId: String, photo: MediaAsset, description: String?, work: CloudWork): CloudOutcome<CloudOutput> =
        answer(PhotoCall(CloudJobKind.ENHANCE, projectId, photo, description = description), work)

    private suspend fun answer(call: PhotoCall, work: CloudWork): CloudOutcome<CloudOutput> {
        calls += call
        gate?.await()
        outcome?.let { return it }
        val file = work.newFile("png")
        TestPng.write(file, resultWidth ?: call.photo.displayWidth.coerceAtLeast(1), resultHeight ?: call.photo.displayHeight.coerceAtLeast(1))
        return CloudOutcome.Ok(CloudOutput.FileResult(file, "image/png"))
    }
}
