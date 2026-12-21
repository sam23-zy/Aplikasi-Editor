package com.frameflow.studio.core.designsystem.component

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme

/** Real progress in 0..1, or indeterminate when [progress] is null. Never faked. */
@Composable
fun FfLinearProgress(progress: Float?, modifier: Modifier = Modifier) {
    val colors = FrameflowTheme.colors
    val barModifier = modifier.fillMaxWidth().height(3.dp)
    if (progress == null) {
        LinearProgressIndicator(
            modifier = barModifier,
            color = colors.accent,
            trackColor = colors.surface3,
            strokeCap = StrokeCap.Round,
        )
    } else {
        LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = barModifier,
            color = colors.accent,
            trackColor = colors.surface3,
            strokeCap = StrokeCap.Round,
            gapSize = 0.dp,
            drawStopIndicator = {},
        )
    }
}

@Composable
fun FfSpinner(modifier: Modifier = Modifier, size: Dp = 20.dp) {
    CircularProgressIndicator(
        modifier = modifier.size(size),
        color = FrameflowTheme.colors.textSecondary,
        strokeWidth = 2.dp,
        strokeCap = StrokeCap.Round,
    )
}
