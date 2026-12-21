package com.frameflow.studio.feature.projects

import android.content.res.Resources
import android.text.format.DateUtils
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.component.FfIconButton
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ProjectSummary
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.TimeFormat
import com.frameflow.studio.core.ui.ProjectThumbnail

/** Narrow enough for two columns on the smallest phones, more on tablets. */
private val MIN_TILE_WIDTH = 132.dp

/** Portrait, between the 9:16 of most edits and the square of photos. */
private const val THUMBNAIL_ASPECT = 4f / 5f

private val BadgeText = Color.White
private val BadgeFill = Color.Black.copy(alpha = 0.55f)

/** Projects as thumbnails with their name and when they were edited underneath; no boxes around them. */
@Composable
internal fun ProjectGrid(
    projects: List<ProjectSummary>,
    onOpen: (projectId: String) -> Unit,
    onMenu: (projectId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = FrameflowTheme.spacing
    val now = remember(projects) { System.currentTimeMillis() }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(MIN_TILE_WIDTH),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = spacing.screen, end = spacing.screen, top = spacing.sm, bottom = spacing.xxl),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalArrangement = Arrangement.spacedBy(spacing.lg),
    ) {
        items(projects, key = { it.id }) { project ->
            ProjectTile(
                project = project,
                nowMillis = now,
                onOpen = { onOpen(project.id) },
                onMenu = { onMenu(project.id) },
                modifier = Modifier.animateItem(),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProjectTile(
    project: ProjectSummary,
    nowMillis: Long,
    onOpen: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FrameflowTheme.colors
    val spacing = FrameflowTheme.spacing
    val resources = LocalResources.current
    val optionsLabel = stringResource(R.string.projects_cd_options, project.name)
    Column(
        modifier
            .clip(FrameflowTheme.shapes.small)
            .combinedClickable(
                onClickLabel = stringResource(R.string.projects_open),
                onLongClickLabel = optionsLabel,
                onLongClick = onMenu,
                onClick = onOpen,
            ),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(THUMBNAIL_ASPECT)) {
            ProjectThumbnail(project.thumbnailPath, project.type, Modifier.matchParentSize())
            if (project.type == ProjectType.VIDEO) {
                Text(
                    text = TimeFormat.duration(project.durationUs),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(spacing.sm)
                        .background(BadgeFill, FrameflowTheme.shapes.tag)
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                    style = FrameflowTheme.typography.numeric,
                    color = BadgeText,
                )
            }
        }
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f).padding(top = spacing.sm)) {
                Text(
                    text = project.name,
                    style = FrameflowTheme.typography.bodyStrong,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = project.whenEdited(resources, nowMillis),
                    style = FrameflowTheme.typography.caption,
                    color = colors.textTertiary,
                    maxLines = 1,
                )
            }
            FfIconButton(
                icon = FfIcons.More,
                contentDescription = optionsLabel,
                onClick = onMenu,
                tint = colors.textSecondary,
                iconSize = 20.dp,
            )
        }
    }
}

/** "Just now", "5 min. ago", "Yesterday" or a date, as Home says it. */
internal fun ProjectSummary.whenEdited(resources: Resources, nowMillis: Long): String =
    if (nowMillis - updatedAtMillis < DateUtils.MINUTE_IN_MILLIS) {
        resources.getString(R.string.projects_edited_just_now)
    } else {
        DateUtils.getRelativeTimeSpanString(
            updatedAtMillis,
            nowMillis,
            DateUtils.MINUTE_IN_MILLIS,
            DateUtils.FORMAT_ABBREV_RELATIVE,
        ).toString()
    }

/** "5 min. ago · 0:42" for a video, "Just now · Photo" for a photo. */
internal fun ProjectSummary.details(resources: Resources, nowMillis: Long): String {
    val length = when (type) {
        ProjectType.VIDEO -> TimeFormat.duration(durationUs)
        ProjectType.PHOTO -> resources.getString(R.string.projects_photo)
    }
    return resources.getString(R.string.projects_details, whenEdited(resources, nowMillis), length)
}
