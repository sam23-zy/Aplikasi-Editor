package com.frameflow.studio.feature.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.component.FfTag
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.TimeFormat
import com.frameflow.studio.core.ui.MediaThumbnail

private val TileSize = 64.dp

/** The main track's clips in order, then a tile to add media. Tapping a clip selects it. */
@Composable
internal fun ClipStrip(
    clips: List<ClipUi>,
    selectedClipId: String?,
    onSelectClip: (String?) -> Unit,
    onAddMedia: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = FrameflowTheme.spacing
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = spacing.screen, vertical = spacing.md),
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        itemsIndexed(clips, key = { _, clip -> clip.id }) { index, clip ->
            val selected = clip.id == selectedClipId
            ClipTile(
                clip = clip,
                position = index + 1,
                selected = selected,
                onClick = { onSelectClip(if (selected) null else clip.id) },
            )
        }
        item(key = "add") { AddTile(onAddMedia) }
    }
}

@Composable
private fun ClipTile(clip: ClipUi, position: Int, selected: Boolean, onClick: () -> Unit) {
    val colors = FrameflowTheme.colors
    val shape = FrameflowTheme.shapes.small
    val duration = TimeFormat.duration(clip.durationUs)
    val description = stringResource(
        if (clip.offline) R.string.editor_clip_description_offline else R.string.editor_clip_description,
        position,
        duration,
    )
    val selectedLabel = stringResource(R.string.editor_selected)
    Box(
        modifier = Modifier
            .size(TileSize)
            .clip(shape)
            .border(if (selected) 2.dp else 0.dp, if (selected) colors.accent else Color.Transparent, shape)
            .semantics {
                contentDescription = description
                this.selected = selected
                if (selected) stateDescription = selectedLabel
            }
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Box(Modifier.matchParentSize().clearAndSetSemantics { }) {
            MediaThumbnail(
                uri = clip.uri,
                kind = clip.kind,
                rotationDegrees = clip.rotationDegrees,
                modifier = Modifier
                    .matchParentSize()
                    .alpha(if (clip.offline) 0.35f else 1f),
            )
            if (clip.offline) {
                FfIconImage(
                    FfIcons.Warning,
                    contentDescription = null,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(20.dp),
                    tint = colors.textPrimary,
                )
            }
            Text(
                text = duration,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f))))
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                style = FrameflowTheme.typography.numeric,
                color = Color.White,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun AddTile(onClick: () -> Unit) {
    val colors = FrameflowTheme.colors
    val shape = FrameflowTheme.shapes.small
    val label = stringResource(R.string.editor_add_media)
    Box(
        modifier = Modifier
            .size(TileSize)
            .clip(shape)
            .border(1.dp, colors.hairline, shape)
            .semantics { contentDescription = label }
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        FfIconImage(FfIcons.Add, contentDescription = null, modifier = Modifier.size(24.dp), tint = colors.textSecondary)
    }
}

/** What can be done with the selected clip: relink it when its media is offline, or remove it. */
@Composable
internal fun SelectedClipBar(clip: ClipUi, position: Int, onRelink: () -> Unit, onRemove: () -> Unit) {
    val spacing = FrameflowTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = spacing.screen, end = spacing.screen, bottom = spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        Text(
            text = stringResource(R.string.editor_clip_label, position, TimeFormat.duration(clip.durationUs)),
            modifier = Modifier.weight(1f),
            style = FrameflowTheme.typography.bodySmall,
            color = FrameflowTheme.colors.textSecondary,
            maxLines = 1,
        )
        if (clip.offline) {
            FfTag(stringResource(R.string.editor_offline))
            FfButton(
                text = stringResource(R.string.editor_relink),
                onClick = onRelink,
                style = FfButtonStyle.Secondary,
                icon = FfIcons.Link,
                compact = true,
            )
        }
        FfButton(
            text = stringResource(R.string.editor_remove),
            onClick = onRemove,
            style = FfButtonStyle.Outline,
            icon = FfIcons.Delete,
            compact = true,
        )
    }
}
