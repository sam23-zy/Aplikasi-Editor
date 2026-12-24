package com.frameflow.studio.core.testing

import com.frameflow.studio.core.media.analysis.SceneFinder
import com.frameflow.studio.core.model.MediaAsset
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred

/**
 * Finds the [cuts] that fall inside the range asked for, or throws [failure]; [requests] lists the
 * asset ids and ranges asked for. While [gate] is set, it reports half its progress and waits.
 */
class FakeSceneFinder : SceneFinder {
    var cuts: List<Long> = emptyList()
    var failure: IOException? = null
    var gate: CompletableDeferred<Unit>? = null
    val requests = mutableListOf<Triple<String, Long, Long>>()

    override suspend fun find(asset: MediaAsset, projectId: String, fromUs: Long, toUs: Long, onProgress: (Float) -> Unit): List<Long> {
        requests += Triple(asset.id, fromUs, toUs)
        onProgress(0f)
        gate?.let {
            onProgress(0.5f)
            it.await()
        }
        failure?.let { throw it }
        onProgress(1f)
        return cuts.filter { it > fromUs && it < toUs }
    }
}
