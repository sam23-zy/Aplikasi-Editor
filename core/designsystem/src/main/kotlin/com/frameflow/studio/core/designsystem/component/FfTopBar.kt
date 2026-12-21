package com.frameflow.studio.core.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.R
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme

/**
 * A plain top bar on the canvas: optional back button, a title (or custom
 * [titleContent]) and trailing [actions]. No fill, no elevation.
 */
@Composable
fun FfTopBar(
    title: String?,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    large: Boolean = false,
    windowInsets: WindowInsets = WindowInsets.statusBars,
    titleContent: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(windowInsets)
            .height(if (large) 64.dp else 56.dp)
            .padding(start = if (onBack == null) FrameflowTheme.spacing.screen else 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            FfIconButton(FfIcons.Back, stringResource(R.string.ff_cd_back), onBack)
            Spacer(Modifier.width(4.dp))
        }
        Box(Modifier.weight(1f)) {
            when {
                titleContent != null -> titleContent()
                title != null -> Text(
                    text = title,
                    modifier = Modifier.semantics { heading() },
                    style = if (large) FrameflowTheme.typography.title else FrameflowTheme.typography.heading,
                    color = FrameflowTheme.colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        actions()
    }
}
