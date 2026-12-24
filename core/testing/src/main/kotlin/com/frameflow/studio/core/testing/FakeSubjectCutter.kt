package com.frameflow.studio.core.testing

import com.frameflow.studio.core.ai.engine.AiProgress
import com.frameflow.studio.core.ai.engine.CutoutResult
import com.frameflow.studio.core.ai.engine.SubjectCutter
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.OwnedMedia
import kotlinx.coroutines.CompletableDeferred

/**
 * Gives [findResult] for a subject and [cutOutResult] for a cut-out picture (by default one made
 * from the picture asked for); [requests] lists "find:<asset id>" and "cutOut:<asset id>". While
 * [gate] is set, it reports [gateProgress] and waits.
 */
class FakeSubjectCutter : SubjectCutter {
    var findResult: CutoutResult = CutoutResult.Mask(OwnedMedia.projectUri("cutout-mask1.png"))
    var cutOutResult: CutoutResult? = null
    var gate: CompletableDeferred<Unit>? = null
    var gateProgress: AiProgress = AiProgress.Working(0.5f)
    val requests = mutableListOf<String>()

    override suspend fun findSubject(projectId: String, picture: MediaAsset, onProgress: (AiProgress) -> Unit): CutoutResult {
        requests += "find:${picture.id}"
        pause(onProgress)
        return findResult
    }

    override suspend fun cutOut(projectId: String, picture: MediaAsset, onProgress: (AiProgress) -> Unit): CutoutResult {
        requests += "cutOut:${picture.id}"
        pause(onProgress)
        return cutOutResult ?: CutoutResult.Picture(cutOutOf(picture))
    }

    private suspend fun pause(onProgress: (AiProgress) -> Unit) {
        onProgress(AiProgress.Working(0f))
        gate?.let {
            onProgress(gateProgress)
            it.await()
        }
        onProgress(AiProgress.Working(1f))
    }

    companion object {
        /** The picture a cut-out of [picture] gives: a project PNG of the same size and name. */
        fun cutOutOf(picture: MediaAsset): MediaAsset = MediaAsset(
            id = "cut-${picture.id}",
            uri = OwnedMedia.projectUri("cutout-cut-${picture.id}.png"),
            kind = MediaKind.IMAGE,
            displayName = picture.displayName,
            mimeType = "image/png",
            width = picture.width,
            height = picture.height,
        )
    }
}
