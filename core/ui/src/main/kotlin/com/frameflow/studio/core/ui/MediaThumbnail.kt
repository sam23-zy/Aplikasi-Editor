package com.frameflow.studio.core.ui

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.thumbnail.ThumbnailRequest
import com.frameflow.studio.core.model.MediaKind

/** Thumbnails are decoded at this size: sharp in a three-column grid on a dense phone screen. */
const val THUMBNAIL_SIZE_PX = 384

/**
 * A small, cached picture of a photo or video, cropped to fill. Shows the surface colour
 * until the picture loads, or if it cannot be made.
 */
@Composable
fun MediaThumbnail(
    uri: String,
    kind: MediaKind,
    modifier: Modifier = Modifier,
    rotationDegrees: Int = 0,
    sizePx: Int = THUMBNAIL_SIZE_PX,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val request = remember(uri, kind, sizePx, rotationDegrees) { ThumbnailRequest(uri, kind, sizePx, rotationDegrees) }
    AsyncImage(
        model = request,
        contentDescription = null,
        modifier = modifier.background(FrameflowTheme.colors.surface2),
        contentScale = contentScale,
    )
}
