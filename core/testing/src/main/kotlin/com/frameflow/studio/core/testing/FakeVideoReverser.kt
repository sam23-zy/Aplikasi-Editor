package com.frameflow.studio.core.testing

import com.frameflow.studio.core.media.edit.ReverseException
import com.frameflow.studio.core.media.edit.VideoReverser
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.OwnedMedia
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred

/**
 * Renders nothing: each copy is the source's asset, as long as the range, named as the app names a
 * reversed copy. It reports [steps] as progress, then waits for [hold] while it is set (a cancelled
 * caller stops waiting, counted in [cancelled]), then throws [failure] when it is set. [requests]
 * records each as `assetId:fromUs-toUs`.
 */
class FakeVideoReverser : VideoReverser {
    var steps: List<Float> = listOf(0f, 0.5f, 1f)
    var hold: CompletableDeferred<Unit>? = null
    var failure: ReverseException? = null
    val requests = mutableListOf<String>()
    var cancelled = 0
        private set

    override suspend fun reverse(
        projectId: String,
        asset: MediaAsset,
        fromUs: Long,
        toUs: Long,
        newAssetId: String,
        onProgress: (Float) -> Unit,
    ): MediaAsset {
        requests += "${asset.id}:$fromUs-$toUs"
        steps.forEach(onProgress)
        try {
            hold?.await()
        } catch (e: CancellationException) {
            cancelled++
            throw e
        }
        failure?.let { throw it }
        val name = "reverse-${asset.id}-$fromUs-$toUs.mp4"
        return asset.copy(id = newAssetId, uri = OwnedMedia.projectUri(name), displayName = name, durationUs = toUs - fromUs)
    }
}
