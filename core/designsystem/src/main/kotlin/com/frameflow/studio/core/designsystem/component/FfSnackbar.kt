package com.frameflow.studio.core.designsystem.component

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme

/** Short messages at the bottom of a screen, on the raised surface. */
@Composable
fun FfSnackbarHost(state: SnackbarHostState, modifier: Modifier = Modifier) {
    val colors = FrameflowTheme.colors
    SnackbarHost(state, modifier) { data ->
        Snackbar(
            snackbarData = data,
            modifier = Modifier.padding(horizontal = FrameflowTheme.spacing.lg, vertical = FrameflowTheme.spacing.sm),
            shape = FrameflowTheme.shapes.medium,
            containerColor = colors.surface3,
            contentColor = colors.textPrimary,
            actionColor = colors.textPrimary,
            dismissActionContentColor = colors.textSecondary,
        )
    }
}
