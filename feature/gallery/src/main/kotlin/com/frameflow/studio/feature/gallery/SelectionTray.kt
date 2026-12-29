package com.frameflow.studio.feature.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfDivider
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.store.DeviceMedia
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.TimeFormat
import com.frameflow.studio.core.ui.MediaThumbnail
import com.frameflow.studio.core.ui.TestTags

/** The picked items in order (tap one to take it out), their count and length, and the main action. */
@Composable
internal fun SelectionTray(
    mode: GalleryMode,
    maxSelection: Int,
    items: List<DeviceMedia>,
    totalDurationUs: Long,
    onRemove: (Long) -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FrameflowTheme.colors
    val spacing = FrameflowTheme.spacing
    val strip = rememberLazyListState()
    LaunchedEffect(items.size) {
        if (items.isNotEmpty()) strip.animateScrollToItem(items.lastIndex)
    }
    Column(
        modifier
            .fillMaxWidth()
            .background(colors.surface1)
            .navigationBarsPadding(),
    ) {
        FfDivider()
        if (maxSelection > 1) {
            LazyRow(
                state = strip,
                contentPadding = PaddingValues(start = spacing.screen, end = spacing.screen, top = spacing.md),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
                    TrayItem(order = index + 1, item = item, onRemove = { onRemove(item.id) })
                }
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.screen, vertical = spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = pluralStringResource(R.plurals.gallery_selected_count, items.size, items.size),
                    style = FrameflowTheme.typography.bodyStrong,
                    color = colors.textPrimary,
                )
                if (MediaKind.VIDEO in mode.kinds) {
                    Text(
                        text = TimeFormat.duration(totalDurationUs),
                        style = FrameflowTheme.typography.numeric,
                        color = colors.textSecondary,
                    )
                }
            }
            FfButton(
                text = stringResource(mode.actionRes()),
                onClick = onConfirm,
                modifier = Modifier.testTag(TestTags.GALLERY_CONFIRM),
            )
        }
    }
}

@Composable
private fun TrayItem(order: Int, item: DeviceMedia, onRemove: () -> Unit) {
    val removeLabel = stringResource(R.string.gallery_cd_remove, order)
    Box(
        Modifier
            .size(56.dp)
            .clip(FrameflowTheme.shapes.small)
            .clickable(onClickLabel = removeLabel, role = Role.Button, onClick = onRemove)
            .semantics { contentDescription = removeLabel },
    ) {
        MediaThumbnail(item.uri, item.kind, Modifier.fillMaxSize(), rotationDegrees = item.orientation)
        SelectionMarker(order, Modifier.align(Alignment.TopStart).padding(3.dp), compact = true)
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(3.dp)
                .size(16.dp)
                .background(Color.Black.copy(alpha = 0.55f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            FfIconImage(FfIcons.Close, null, Modifier.size(12.dp), tint = Color.White)
        }
    }
}
