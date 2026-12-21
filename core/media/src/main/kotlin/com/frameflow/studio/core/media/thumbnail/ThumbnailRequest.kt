package com.frameflow.studio.core.media.thumbnail

import com.frameflow.studio.core.model.MediaKind

/**
 * A square-ish thumbnail of a photo or video, loaded through Coil. [rotationDegrees] is the
 * photo's known rotation, used where the system thumbnail is not already upright.
 */
data class ThumbnailRequest(
    val uri: String,
    val kind: MediaKind,
    val sizePx: Int,
    val rotationDegrees: Int = 0,
)
