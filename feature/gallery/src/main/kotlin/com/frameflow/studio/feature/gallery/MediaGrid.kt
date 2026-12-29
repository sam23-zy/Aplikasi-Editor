package com.frameflow.studio.feature.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.store.DeviceMedia
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.TimeFormat
import com.frameflow.studio.core.ui.MediaThumbnail
import com.frameflow.studio.core.ui.TestTags

/** Smallest cell width: three columns on phones, more on wide screens. */
private val CellMinSize = 110.dp
private val CellGap = 2.dp

/** Pictures over media are always light on a dark veil, whatever the theme. */
private val OverlayText = Color.White
private val SelectedVeil = Color.Black.copy(alpha = 0.28f)

/** Square thumbnails; tap picks or unpicks, long-press previews. */
@Composable
internal fun MediaGrid(
    items: List<DeviceMedia>,
    selection: SelectionState,
    onToggle: (DeviceMedia) -> Unit,
    onPreview: (DeviceMedia) -> Unit,
    modifier: Modifier = Modifier,
    state: LazyGridState = rememberLazyGridState(),
    contentPadding: PaddingValues = PaddingValues(),
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(CellMinSize),
        modifier = modifier.fillMaxSize(),
        state = state,
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(CellGap),
        verticalArrangement = Arrangement.spacedBy(CellGap),
    ) {
        items(items, key = { it.id }, contentType = { it.kind }) { item ->
            MediaCell(item = item, order = selection.orderOf(item.id), onToggle = onToggle, onPreview = onPreview)
        }
    }
}

@Composable
private fun MediaCell(
    item: DeviceMedia,
    order: Int?,
    onToggle: (DeviceMedia) -> Unit,
    onPreview: (DeviceMedia) -> Unit,
) {
    val picked = order != null
    val description = if (item.kind == MediaKind.VIDEO) {
        stringResource(R.string.gallery_cd_video, TimeFormat.duration(item.durationMs * 1_000))
    } else {
        stringResource(R.string.gallery_cd_photo)
    }
    val state = if (order != null) {
        stringResource(R.string.gallery_cd_selected, order)
    } else {
        stringResource(R.string.gallery_cd_not_selected)
    }
    val previewLabel = stringResource(R.string.gallery_cd_preview)
    Box(
        Modifier
            .aspectRatio(1f)
            .testTag(TestTags.galleryTile(item.id))
            .combinedClickable(
                onLongClickLabel = previewLabel,
                onLongClick = { onPreview(item) },
                onClick = { onToggle(item) },
            )
            .semantics {
                contentDescription = description
                stateDescription = state
                selected = picked
            },
    ) {
        MediaThumbnail(item.uri, item.kind, Modifier.fillMaxSize(), rotationDegrees = item.orientation)
        if (picked) {
            Box(
                Modifier
                    .matchParentSize()
                    .background(SelectedVeil)
                    .border(2.dp, FrameflowTheme.colors.accent),
            )
        }
        if (item.kind == MediaKind.VIDEO) {
            DurationLabel(item.durationMs, Modifier.align(Alignment.BottomCenter))
        }
        SelectionMarker(order, Modifier.align(Alignment.TopEnd).padding(6.dp))
    }
}

@Composable
private fun DurationLabel(durationMs: Long, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))))
            .padding(start = 6.dp, end = 6.dp, top = 14.dp, bottom = 4.dp),
        contentAlignment = Alignment.BottomEnd,
    ) {
        Text(
            text = TimeFormat.duration(durationMs * 1_000),
            style = FrameflowTheme.typography.numeric,
            color = OverlayText,
        )
    }
}

/** The pick number on an accent pill, or an empty ring when not picked. */
@Composable
internal fun SelectionMarker(order: Int?, modifier: Modifier = Modifier, compact: Boolean = false) {
    val size = if (compact) 18.dp else 22.dp
    if (order != null) {
        Box(
            modifier
                .height(size)
                .widthIn(min = size)
                .background(FrameflowTheme.colors.accent, CircleShape)
                .padding(horizontal = 5.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(order.toString(), style = FrameflowTheme.typography.numeric, color = FrameflowTheme.colors.onAccent)
        }
    } else {
        Box(
            modifier
                .size(size)
                .background(Color.Black.copy(alpha = 0.18f), CircleShape)
                .border(1.5.dp, OverlayText.copy(alpha = 0.85f), CircleShape),
        )
    }
}
