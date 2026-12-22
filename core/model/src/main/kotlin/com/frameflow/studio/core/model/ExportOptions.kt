package com.frameflow.studio.core.model

/** The file types a photo can be saved as. */
enum class PhotoFormat(val extension: String, val mimeType: String) {
    JPEG("jpg", "image/jpeg"),
    PNG("png", "image/png"),
    WEBP("webp", "image/webp"),
}
