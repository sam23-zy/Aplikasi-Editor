package com.frameflow.studio.core.media.thumbnail

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import androidx.core.net.toUri
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.key.Keyer
import coil3.request.Options
import com.frameflow.studio.core.model.MediaKind
import java.io.IOException

/**
 * Loads [ThumbnailRequest]s for Coil: the system's cached thumbnail where there is one
 * (`ContentResolver.loadThumbnail` from Android 10, MediaStore thumbnails before), otherwise a
 * sampled decode of the photo or a frame of the video.
 */
class ThumbnailFetcher(
    private val context: Context,
    private val request: ThumbnailRequest,
) : Fetcher {

    override suspend fun fetch(): FetchResult {
        val uri = request.uri.toUri()
        val bitmap = systemThumbnail(uri) ?: decoded(uri) ?: throw IOException("No thumbnail for ${request.uri}")
        return ImageFetchResult(image = bitmap.asImage(), isSampled = true, dataSource = DataSource.DISK)
    }

    private fun systemThumbnail(uri: Uri): Bitmap? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            context.contentResolver.loadThumbnail(uri, Size(request.sizePx, request.sizePx), null)
        } else {
            legacyThumbnail(uri)
        }
    } catch (_: Exception) {
        // Not every provider makes thumbnails; fall back to decoding the media ourselves.
        null
    }

    @Suppress("DEPRECATION")
    private fun legacyThumbnail(uri: Uri): Bitmap? {
        if (uri.authority != MediaStore.AUTHORITY) return null
        val id = ContentUris.parseId(uri).takeIf { it >= 0 } ?: return null
        val resolver = context.contentResolver
        return when (request.kind) {
            MediaKind.IMAGE -> MediaStore.Images.Thumbnails.getThumbnail(resolver, id, MediaStore.Images.Thumbnails.MINI_KIND, null)
                ?.let { MediaBitmaps.fitAndRotate(it, request.sizePx, request.rotationDegrees) }
            MediaKind.VIDEO -> MediaStore.Video.Thumbnails.getThumbnail(resolver, id, MediaStore.Video.Thumbnails.MINI_KIND, null)
            MediaKind.AUDIO -> null
        }
    }

    private fun decoded(uri: Uri): Bitmap? = when (request.kind) {
        MediaKind.IMAGE -> MediaBitmaps.photo(
            context,
            uri,
            request.sizePx,
            request.rotationDegrees.takeIf { it != 0 } ?: MediaBitmaps.photoRotation(context, uri),
        )
        MediaKind.VIDEO -> MediaBitmaps.videoFrame(context, uri, atUs = 0, maxSizePx = request.sizePx)
        MediaKind.AUDIO -> null
    }

    class Factory(context: Context) : Fetcher.Factory<ThumbnailRequest> {
        private val appContext = context.applicationContext

        override fun create(data: ThumbnailRequest, options: Options, imageLoader: ImageLoader): Fetcher =
            ThumbnailFetcher(appContext, data)
    }

    /** Lets Coil keep thumbnails in its memory cache. */
    class Key : Keyer<ThumbnailRequest> {
        override fun key(data: ThumbnailRequest, options: Options): String = "thumb:${data.uri}@${data.sizePx}"
    }
}
