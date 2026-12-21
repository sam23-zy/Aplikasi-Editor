package com.frameflow.studio.core.designsystem.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.icon.FfIcon
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme

/** Opacity of controls whose feature is not built yet: they stay tappable and explain themselves. */
const val FF_DIMMED_ALPHA = 0.45f

/**
 * A flat row: optional icon or [leading] content (e.g. a thumbnail), title,
 * subtitle and [trailing] content. [dimmed] rows stay clickable.
 */
@Composable
fun FfListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: FfIcon? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    dimmed: Boolean = false,
    titleMaxLines: Int = 1,
    onClick: (() -> Unit)? = null,
) {
    val colors = FrameflowTheme.colors
    val spacing = FrameflowTheme.spacing
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 56.dp)
            .padding(horizontal = spacing.screen, vertical = spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.lg),
    ) {
        val contentAlpha = if (dimmed) Modifier.alpha(FF_DIMMED_ALPHA) else Modifier
        when {
            leading != null -> leading()
            icon != null -> FfIconImage(icon, null, Modifier.size(22.dp).then(contentAlpha), tint = colors.textSecondary)
        }
        Column(Modifier.weight(1f).then(contentAlpha)) {
            Text(
                text = title,
                style = FrameflowTheme.typography.body,
                color = colors.textPrimary,
                maxLines = titleMaxLines,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = FrameflowTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing?.invoke()
    }
}
