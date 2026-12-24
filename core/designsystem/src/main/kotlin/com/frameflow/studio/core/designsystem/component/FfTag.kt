package com.frameflow.studio.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.theme.FfColors
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme

enum class FfTagStyle {
    /** Quiet filled label. */
    Neutral,

    /** State that matters (e.g. "Available"). The only coloured tag. */
    Accent,

    /** Hairline outline (e.g. a feature that is built but can't run on this phone). */
    Outline,

    /** De-emphasised (e.g. "Soon"). */
    Muted,
}

@Composable
fun FfTag(text: String, modifier: Modifier = Modifier, style: FfTagStyle = FfTagStyle.Neutral) {
    val shape = FrameflowTheme.shapes.tag
    val (background, foreground, border) = FrameflowTheme.colors.tagColors(style)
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

internal data class TagColors(val background: Color, val foreground: Color, val border: Color)

/** A tag's colours; a translucent [TagColors.background] sits on the canvas. */
internal fun FfColors.tagColors(style: FfTagStyle): TagColors = when (style) {
    FfTagStyle.Neutral -> TagColors(surface3, textSecondary, Color.Transparent)
    FfTagStyle.Accent -> TagColors(accent.copy(alpha = 0.14f), accentText, Color.Transparent)
    FfTagStyle.Outline -> TagColors(Color.Transparent, textSecondary, hairline)
    FfTagStyle.Muted -> TagColors(surface2, textSecondary, Color.Transparent)
}
