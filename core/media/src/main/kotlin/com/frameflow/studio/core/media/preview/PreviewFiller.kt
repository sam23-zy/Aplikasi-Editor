package com.frameflow.studio.core.media.preview

import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.EditedMediaItem

/**
 * A black video that is never seen: in a layered preview it plays wherever a layer of video has
 * nothing, in place of a gap.
 *
 * Media3's preview cannot take a layer from video to a gap or a photo. The layer's video waits for
 * the compositor to show its last frame before it lets the gap begin, and the compositor waits for
 * that same layer's next frame before it shows the last one, so the picture stops there and the
 * preview never ends. From video to video one decoder goes straight on, as long as the player has
 * no video pre-warming (see `ProjectPreviewPlayer.builder`) and the next video starts at the start
 * of its file or at a key frame (see [LeadInDropEffect]); the filler starts at its file's start
 * every time. The compositor hides the filler:
 * [com.frameflow.studio.core.media.render.LayerCompositorSettings] shows a layer's input only
 * where the layer has media of its kind.
 */
@OptIn(UnstableApi::class)
internal object PreviewFiller {
    /** 30 s of 176×144 black at 30 frames a second, a key frame every second, in the module's assets. */
    const val URI = "asset:///media/frameflow_filler.mp4"
    const val DURATION_US = 30_000_000L

    /** The media id of every filler item, so it is never taken for a clip. */
    const val MEDIA_ID = "frameflow:filler"

    /** Filler lasting [durationUs], in pieces no longer than the file. */
    fun items(durationUs: Long): List<EditedMediaItem> = buildList {
        var restUs = durationUs
        while (restUs > 0) {
            val lengthUs = minOf(restUs, DURATION_US)
            add(item(lengthUs))
            restUs -= lengthUs
        }
    }

    private fun item(lengthUs: Long): EditedMediaItem {
        val media = MediaItem.Builder()
            .setUri(URI)
            .setMediaId(MEDIA_ID)
            .setMimeType(MimeTypes.VIDEO_MP4)
            .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionUs(0).setEndPositionUs(lengthUs).build())
            .build()
        return EditedMediaItem.Builder(media).setDurationUs(DURATION_US).build()
    }
}
