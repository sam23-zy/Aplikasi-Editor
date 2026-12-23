package com.frameflow.studio.core.media.edit

import com.frameflow.studio.core.model.MediaAsset

/** Makes reversed copies of videos, picture and sound, for Reverse. */
interface VideoReverser {
    /**
     * [asset]'s source from [fromUs] to [toUs], picture and sound, reversed into project
     * [projectId]'s media as `reverse-<asset id>-<fromUs>-<toUs>.mp4`. It is returned as a VIDEO
     * asset with id [newAssetId].
     * - A finished copy of the same range is reused without rendering.
     * - [onProgress] gets 0..1.
     * - Cancelling stops it, and nothing is left under the final name.
     * Throws [ReverseException] when it cannot.
     */
    suspend fun reverse(
        projectId: String,
        asset: MediaAsset,
        fromUs: Long,
        toUs: Long,
        newAssetId: String,
        onProgress: (Float) -> Unit,
    ): MediaAsset
}

/** Why a video could not be reversed. */
class ReverseException(val reason: Reason, cause: Throwable? = null) : Exception("Reverse failed: $reason", cause) {
    enum class Reason {
        /** The video could not be opened or has no picture in the range. */
        SOURCE_UNREADABLE,

        /** HDR video, which Reverse does not render. */
        HDR,

        /** The phone's decoder or encoder failed, or has no size that fits. */
        ENCODER,

        /** The device ran out of space for the copy. */
        NO_SPACE,
    }
}
