package com.frameflow.studio.feature.editor

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.frameflow.studio.core.designsystem.component.FfDivider
import com.frameflow.studio.core.designsystem.component.FfEmptyState
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.MediaKind

private const val MAX_ZOOM = 5f
private const val DOUBLE_TAP_ZOOM = 2.5f

/** Largest side the photo is decoded at: sharp when zoomed in, without holding a full-size bitmap. */
private const val PHOTO_DECODE_PX = 2560

/** A photo project: the photo (pinch or double-tap to zoom) and its details. */
@Composable
internal fun PhotoWorkspace(
    photo: PhotoUi?,
    onRelink: (assetId: String, kind: MediaKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = FrameflowTheme.spacing
    Column(modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = spacing.screen, vertical = spacing.md)
                .clipToBounds(),
            contentAlignment = Alignment.Center,
        ) {
            if (photo == null || photo.offline) {
                FfEmptyState(
                    icon = FfIcons.Warning,
                    title = stringResource(R.string.editor_photo_unavailable),
                    message = stringResource(R.string.editor_photo_unavailable_message),
                    actionLabel = photo?.let { stringResource(R.string.editor_relink) },
                    onAction = photo?.let { { onRelink(it.assetId, MediaKind.IMAGE) } },
                )
            } else {
                ZoomablePhoto(photo.uri)
            }
        }
        if (photo != null) {
            FfDivider()
            PhotoDetails(photo)
        }
    }
}

@Composable
private fun ZoomablePhoto(uri: String) {
    val context = LocalContext.current
    var scale by remember(uri) { mutableFloatStateOf(1f) }
    var offset by remember(uri) { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }

    fun clampOffset(value: Offset, atScale: Float): Offset {
        val maxX = size.width * (atScale - 1f) / 2f
        val maxY = size.height * (atScale - 1f) / 2f
        return Offset(value.x.coerceIn(-maxX, maxX), value.y.coerceIn(-maxY, maxY))
    }

    val request = remember(uri) { ImageRequest.Builder(context).data(uri).size(PHOTO_DECODE_PX).build() }
    AsyncImage(
        model = request,
        contentDescription = stringResource(R.string.editor_photo_description),
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(uri) {
                size = this.size
                detectTransformGestures { _, pan, zoom, _ ->
                    val newScale = (scale * zoom).coerceIn(1f, MAX_ZOOM)
                    offset = clampOffset(offset + pan, newScale)
                    scale = newScale
                }
            }
            .pointerInput(uri) {
                detectTapGestures(
                    onDoubleTap = {
                        scale = if (scale > 1f) 1f else DOUBLE_TAP_ZOOM
                        offset = Offset.Zero
                    },
                )
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            },
    )
}

@Composable
private fun PhotoDetails(photo: PhotoUi) {
    val context = LocalContext.current
    val spacing = FrameflowTheme.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.screen, vertical = spacing.lg),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        DetailRow(stringResource(R.string.editor_photo_file), photo.displayName)
        if (photo.width > 0 && photo.height > 0) {
            DetailRow(
                stringResource(R.string.editor_photo_dimensions),
                stringResource(R.string.editor_photo_dimensions_value, photo.width, photo.height),
            )
        }
        if (photo.sizeBytes > 0) {
            DetailRow(stringResource(R.string.editor_photo_size), Formatter.formatShortFileSize(context, photo.sizeBytes))
        }
        photo.dateTakenMillis?.let { taken ->
            DetailRow(
                stringResource(R.string.editor_photo_taken),
                DateUtils.formatDateTime(context, taken, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_YEAR),
            )
        }
        Text(
            text = stringResource(R.string.editor_photo_tools_soon),
            modifier = Modifier.padding(top = spacing.sm),
            style = FrameflowTheme.typography.caption,
            color = FrameflowTheme.colors.textTertiary,
        )
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            modifier = Modifier.width(96.dp),
            style = FrameflowTheme.typography.bodySmall,
            color = FrameflowTheme.colors.textTertiary,
        )
        Text(
            text = value,
            style = FrameflowTheme.typography.bodySmall,
            color = FrameflowTheme.colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.MiddleEllipsis,
        )
    }
}
