package com.frameflow.studio.core.testing

import android.graphics.Bitmap
import com.frameflow.studio.core.media.color.LookPictureSource
import com.frameflow.studio.core.media.photo.PhotoImage
import com.frameflow.studio.core.model.ClipTransform

/** Answers every request with [picture] (null, the default, means it cannot be read) and records it in [requests]. */
class FakeLookPictures : LookPictureSource {
    var picture: () -> Bitmap? = { null }
    val requests = mutableListOf<String>()

    override suspend fun photo(image: PhotoImage, transform: ClipTransform, maxPx: Int): Bitmap? {
        requests += "photo:${image.uri}"
        return picture()
    }

    override suspend fun videoFrame(uri: String, atUs: Long, transform: ClipTransform, maxPx: Int): Bitmap? {
        requests += "frame:$uri@$atUs"
        return picture()
    }
}
