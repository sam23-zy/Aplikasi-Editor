package com.frameflow.studio.core.media.thumbnail

/**
 * One frame of the video at [uri], at [timeUs] in the media, for a [widthPx]×[heightPx] tile of
 * the timeline's filmstrip. Loaded through Coil by [VideoFrameFetcher].
 */
data class VideoFrameRequest(
    val uri: String,
    val timeUs: Long,
    val widthPx: Int,
    val heightPx: Int,
)
