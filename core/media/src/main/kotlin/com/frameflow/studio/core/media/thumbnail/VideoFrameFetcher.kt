package com.frameflow.studio.core.media.thumbnail

import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.key.Keyer
import coil3.request.Options
import java.io.IOException

/**
 * Loads [VideoFrameRequest]s for Coil: the key frame nearest the requested time, upright and
 * just large enough to cover the tile. The media itself is only read.
 */
class VideoFrameFetcher(
    private val readers: FrameReaders,
    private val request: VideoFrameRequest,
) : Fetcher {

    override suspend fun fetch(): FetchResult {
        val frame = readers.use(request.uri) { retriever ->
            MediaBitmaps.videoFrameCovering(retriever, request.timeUs, request.widthPx, request.heightPx)
        } ?: throw IOException("No frame at ${request.timeUs} µs in ${request.uri}")
        return ImageFetchResult(image = frame.asImage(), isSampled = true, dataSource = DataSource.DISK)
    }

    /** Reads through the shared [readers], one open reader per clip. */
    class Factory(private val readers: FrameReaders) : Fetcher.Factory<VideoFrameRequest> {
        override fun create(data: VideoFrameRequest, options: Options, imageLoader: ImageLoader): Fetcher =
            VideoFrameFetcher(readers, data)
    }

    /** Lets Coil keep frames in its memory cache, so scrolling back does not decode again. */
    class Key : Keyer<VideoFrameRequest> {
        override fun key(data: VideoFrameRequest, options: Options): String =
            "frame:${data.uri}@${data.timeUs}:${data.widthPx}x${data.heightPx}"
    }
}
