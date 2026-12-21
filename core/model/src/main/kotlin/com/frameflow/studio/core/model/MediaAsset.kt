package com.frameflow.studio.core.model

import kotlinx.serialization.Serializable

/**
 * A piece of media used by a project. Only a reference ([uri]) and probed
 * metadata are stored: the original file is never copied or modified.
 */
@Serializable
data class MediaAsset(
    val id: String,
    val uri: String,
    val kind: MediaKind,
    val displayName: String,
    val mimeType: String? = null,
    /** 0 for images. */
    val durationUs: Long = 0,
    /** Stored (encoded) width before [rotationDegrees] is applied. */
    val width: Int = 0,
    /** Stored (encoded) height before [rotationDegrees] is applied. */
    val height: Int = 0,
    val rotationDegrees: Int = 0,
    val frameRate: Float? = null,
    val hasAudio: Boolean = false,
    val sizeBytes: Long = 0,
    val dateTakenMillis: Long? = null,
    val importedAtMillis: Long = 0,
) {
    val isRotatedSideways: Boolean get() = rotationDegrees % 180 != 0

    /** Width as the viewer sees it, rotation applied. */
    val displayWidth: Int get() = if (isRotatedSideways) height else width

    /** Height as the viewer sees it, rotation applied. */
    val displayHeight: Int get() = if (isRotatedSideways) width else height

    val isVisual: Boolean get() = kind != MediaKind.AUDIO
}
