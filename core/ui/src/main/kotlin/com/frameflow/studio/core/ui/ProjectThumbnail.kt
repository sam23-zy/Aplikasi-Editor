package com.frameflow.studio.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ProjectType
import java.io.File

/**
 * A project's saved cover picture, cropped to fill. Until it loads, or when the project has
 * none, a quiet video or photo mark stands in.
 */
@Composable
fun ProjectThumbnail(thumbnailPath: String?, type: ProjectType, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(FrameflowTheme.shapes.small)
            .background(FrameflowTheme.colors.surface2),
        contentAlignment = Alignment.Center,
    ) {
        FfIconImage(
            icon = if (type == ProjectType.PHOTO) FfIcons.Image else FfIcons.Movie,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = FrameflowTheme.colors.textTertiary,
        )
        if (thumbnailPath != null) {
            val file = remember(thumbnailPath) { File(thumbnailPath) }
            AsyncImage(
                model = file,
                contentDescription = null,
                modifier = Modifier.matchParentSize(),
                contentScale = ContentScale.Crop,
            )
        }
    }
}
