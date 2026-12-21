package com.frameflow.studio.core.media.thumbnail

import android.content.Context
import android.graphics.Bitmap
import androidx.core.net.toUri
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** Makes the picture a project is shown with in lists. */
interface ProjectThumbnailGenerator {
    /**
     * A JPEG of [asset] (the frame at [atUs] for a video) that fits a [maxSizePx] square and is
     * upright; null when the media cannot be read.
     */
    suspend fun generate(asset: MediaAsset, atUs: Long = 0, maxSizePx: Int = DEFAULT_SIZE_PX): ByteArray?

    companion object {
        const val DEFAULT_SIZE_PX = 512
    }
}

class AndroidProjectThumbnailGenerator @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : ProjectThumbnailGenerator {

    override suspend fun generate(asset: MediaAsset, atUs: Long, maxSizePx: Int): ByteArray? = withContext(io) {
        val uri = asset.uri.toUri()
        val bitmap = when (asset.kind) {
            MediaKind.IMAGE -> MediaBitmaps.photo(context, uri, maxSizePx, asset.rotationDegrees)
            MediaKind.VIDEO -> MediaBitmaps.videoFrame(context, uri, atUs, maxSizePx)
            MediaKind.AUDIO -> null
        } ?: return@withContext null
        try {
            ByteArrayOutputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                out.toByteArray()
            }
        } finally {
            bitmap.recycle()
        }
    }

    private companion object {
        const val JPEG_QUALITY = 85
    }
}
