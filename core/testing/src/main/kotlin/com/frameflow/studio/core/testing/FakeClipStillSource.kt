package com.frameflow.studio.core.testing

import android.graphics.Bitmap
import com.frameflow.studio.core.media.thumbnail.ClipStillSource
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.MediaAsset

/** Answers every request with [picture] (null, the default, means it cannot be read) and records it in [requests] as `uri@sourceUs`. */
class FakeClipStillSource : ClipStillSource {
    var picture: () -> Bitmap? = { null }
    val requests = mutableListOf<String>()

    override suspend fun still(asset: MediaAsset, transform: ClipTransform, sourceUs: Long, maxSidePx: Int): Bitmap? {
        requests += "${asset.uri}@$sourceUs"
        return picture()
    }
}
