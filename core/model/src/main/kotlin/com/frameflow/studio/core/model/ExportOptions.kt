package com.frameflow.studio.core.model

/** The file types a photo can be saved as. */
enum class PhotoFormat(val extension: String, val mimeType: String) {
    JPEG("jpg", "image/jpeg"),
    PNG("png", "image/png"),
    WEBP("webp", "image/webp"),
}

/** The video codecs an export can use. Both go into an MP4 file. */
enum class VideoCodec(val mimeType: String) {
    H264("video/avc"),
    H265("video/hevc"),
}

/** How much of the bitrate table an export uses: [factor] times the recommended bitrate. */
enum class ExportQuality(val factor: Float) {
    SMALLER(0.6f),
    RECOMMENDED(1f),
    HIGHER(1.5f),
}
