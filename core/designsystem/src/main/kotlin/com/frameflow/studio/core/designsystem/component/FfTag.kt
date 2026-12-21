package com.frameflow.studio.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme

enum class FfTagStyle {
    /** Quiet filled label. */
    Neutral,

    /** State that matters (e.g. "Available"). The only coloured tag. */
    Accent,

    /** Hairline outline (e.g. a requirement such as "Cloud API"). */
    Outline,

    /** De-emphasised (e.g. "Soon"). */
    Muted,
}

@Composable
fun FfTag(text: String, modifier: Modifier = Modifier, style: FfTagStyle = FfTagStyle.Neutral) {
    val colors = FrameflowTheme.colors
    val shape = FrameflowTheme.shapes.tag
    val (background, foreground, border) = when (style) {
        FfTagStyle.Neutral -> Triple(colors.surface3, colors.textSecondary, Color.Transparent)
        FfTagStyle.Accent -> Triple(colors.accent.copy(alpha = 0.14f), colors.accent, Color.Transparent)
        FfTagStyle.Outline -> Triple(Color.Transparent, colors.textSecondary, colors.hairline)
        FfTagStyle.Muted -> Triple(colors.surface2, colors.textTertiary, Color.Transparent)
    }
    Text(
        text = text,
        modifier = modifier
            .background(background, shape)
            .border(1.dp, border, shape)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        style = FrameflowTheme.typography.caption,
        color = foreground,
        maxLines = 1,
    )
}
