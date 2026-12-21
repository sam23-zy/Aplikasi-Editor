package com.frameflow.studio.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.icon.FfIcon
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme

/** A modal bottom sheet on the first surface step, with a slim handle and optional title. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FfBottomSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = FrameflowTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
        shape = FrameflowTheme.shapes.sheet,
        containerColor = colors.surface1,
        contentColor = colors.textPrimary,
        scrimColor = colors.scrim,
        dragHandle = {
            Box(
                Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .size(width = 32.dp, height = 4.dp)
                    .background(colors.surface3, FrameflowTheme.shapes.tag),
            )
        },
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 8.dp)) {
            if (title != null) {
                Column(
                    Modifier.padding(
                        start = FrameflowTheme.spacing.screen,
                        end = FrameflowTheme.spacing.screen,
                        top = 8.dp,
                        bottom = 12.dp,
                    ),
                ) {
                    Text(
                        text = title,
                        modifier = Modifier.semantics { heading() },
                        style = FrameflowTheme.typography.heading,
                        color = colors.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (subtitle != null) {
                        Spacer(Modifier.height(4.dp))
                        Text(subtitle, style = FrameflowTheme.typography.bodySmall, color = colors.textSecondary)
                    }
                }
            }
            content()
        }
    }
}

/** One action inside an [FfBottomSheet]. */
@Composable
fun FfSheetItem(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: FfIcon? = null,
    destructive: Boolean = false,
    enabled: Boolean = true,
) {
    val colors = FrameflowTheme.colors
    val tint = if (destructive) colors.danger else colors.textPrimary
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 52.dp)
            .padding(horizontal = FrameflowTheme.spacing.screen)
            .then(if (enabled) Modifier else Modifier.alpha(FF_DIMMED_ALPHA)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        if (icon != null) {
            FfIconImage(icon, null, Modifier.size(22.dp), tint = if (destructive) colors.danger else colors.textSecondary)
            Spacer(Modifier.width(16.dp))
        }
        Text(text, style = FrameflowTheme.typography.body, color = tint)
    }
}
