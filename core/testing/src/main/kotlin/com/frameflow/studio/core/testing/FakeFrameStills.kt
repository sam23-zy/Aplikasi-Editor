package com.frameflow.studio.core.testing

import com.frameflow.studio.core.media.edit.FrameStills
import com.frameflow.studio.core.media.edit.FreezeException
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.OwnedMedia
import kotlinx.coroutines.CompletableDeferred

/**
 * Saves no file: each still is an IMAGE asset of the video's size, named as the app names a frozen
 * frame. While [hold] is set each one waits for it (a cancelled caller stops waiting); then
 * [failure], when set, is thrown. [requests] records each as `assetId@sourceUs`.
 */
class FakeFrameStills : FrameStills {
    var failure: FreezeException? = null
    var hold: CompletableDeferred<Unit>? = null
    val requests = mutableListOf<String>()

    override suspend fun still(projectId: String, asset: MediaAsset, sourceUs: Long, newAssetId: String): MediaAsset {
        requests += "${asset.id}@$sourceUs"
        hold?.await()
        failure?.let { throw it }
        val name = "freeze-$newAssetId.png"
        return MediaAsset(
            id = newAssetId,
            uri = OwnedMedia.projectUri(name),
            kind = MediaKind.IMAGE,
            displayName = name,
            mimeType = "image/png",
            width = asset.width,
            height = asset.height,
        )
    }
}
