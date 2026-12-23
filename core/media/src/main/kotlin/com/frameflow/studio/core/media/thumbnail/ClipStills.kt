package com.frameflow.studio.core.media.thumbnail

import android.content.Context
import android.graphics.Bitmap
import androidx.core.net.toUri
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.media.color.decodeSide
import com.frameflow.studio.core.media.color.framedFrame
import com.frameflow.studio.core.media.color.framedPhoto
import com.frameflow.studio.core.media.gl.PixelSize
import com.frameflow.studio.core.media.photo.PhotoImage
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** Pictures of a clip as its frame shows it, before colour, for the editor's stage to draw. */
interface ClipStillSource {
    /**
     * The clip's picture at [sourceUs] (0 for photos): upright, then turned, flipped and cropped by
     * [transform] as its frame shows it, at most [maxSidePx] a side and never enlarged; null when
     * it cannot be read. A video gives the exact frame at that time, not the nearest key frame.
     */
    suspend fun still(asset: MediaAsset, transform: ClipTransform, sourceUs: Long, maxSidePx: Int): Bitmap?
}

class AndroidClipStillSource @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : ClipStillSource {

    override suspend fun still(asset: MediaAsset, transform: ClipTransform, sourceUs: Long, maxSidePx: Int): Bitmap? = withContext(io) {
        when (asset.kind) {
            MediaKind.IMAGE -> framedPhoto(context, PhotoImage(asset.uri, asset.rotationDegrees, PixelSize(asset.width, asset.height)), transform, maxSidePx)
            MediaKind.VIDEO -> MediaBitmaps.exactVideoFrame(context, asset.uri.toUri(), sourceUs, decodeSide(transform, maxSidePx))
                ?.let { frame -> framedFrame(frame, asset.uri, transform, maxSidePx) }
            MediaKind.AUDIO -> null
        }
    }
}
