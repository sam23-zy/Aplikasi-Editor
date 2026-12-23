package com.frameflow.studio.core.media.edit

import com.frameflow.studio.core.model.MediaAsset

/** Saves single frames of videos as pictures, for Freeze. */
interface FrameStills {
    /**
     * The frame of [asset] at [sourceUs], full size and upright, saved as a PNG in project
     * [projectId]'s media as `freeze-<newAssetId>.png`, as an IMAGE asset with id [newAssetId].
     * Throws [FreezeException] when it cannot, leaving no file behind.
     */
    suspend fun still(projectId: String, asset: MediaAsset, sourceUs: Long, newAssetId: String): MediaAsset
}

/** Why a frame could not be frozen. */
class FreezeException(val reason: Reason, cause: Throwable? = null) : Exception("Freeze failed: $reason", cause) {
    enum class Reason {
        /** The video gave no picture at that time. */
        SOURCE_UNREADABLE,

        /** The device ran out of space for the picture. */
        NO_SPACE,

        /** The picture could not be saved for another reason. */
        WRITE_FAILED,
    }
}
