package com.frameflow.studio.core.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.icon.FfIcon
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme

enum class FfButtonStyle {
    /** Monochrome, reverse of the canvas: the one main action on a screen. */
    Primary,

    /** Quiet filled surface. */
    Secondary,

    /** Hairline outline. */
    Outline,

    /** Text only. */
    Ghost,

    /** Destructive confirmation. */
    Danger,
}

@Composable
fun FfButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: FfButtonStyle = FfButtonStyle.Primary,
    icon: FfIcon? = null,
    enabled: Boolean = true,
    compact: Boolean = false,
) {
    val colors = FrameflowTheme.colors
    val shape = FrameflowTheme.shapes.medium
    val height = if (compact) 36.dp else 48.dp
    val padding = PaddingValues(horizontal = if (compact) 14.dp else 20.dp)
    val sized = modifier.defaultMinSize(minHeight = height)
    val content: @Composable () -> Unit = {
        if (icon != null) {
            FfIconImage(icon, contentDescription = null, modifier = Modifier.size(if (compact) 18.dp else 20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = if (compact) FrameflowTheme.typography.label else FrameflowTheme.typography.bodyStrong,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    when (style) {
        FfButtonStyle.Primary, FfButtonStyle.Secondary, FfButtonStyle.Danger -> {
            val (container, onContainer) = when (style) {
                FfButtonStyle.Primary -> colors.primaryButton to colors.onPrimaryButton
                FfButtonStyle.Danger -> colors.danger to Color.White
                else -> colors.surface2 to colors.textPrimary
            }
            Button(
                onClick = onClick,
                modifier = sized,
                enabled = enabled,
                shape = shape,
                contentPadding = padding,
                colors = ButtonDefaults.buttonColors(
                    containerColor = container,
                    contentColor = onContainer,
                    disabledContainerColor = colors.surface2,
                    disabledContentColor = colors.textTertiary,
                ),
            ) { content() }
        }
        FfButtonStyle.Outline -> OutlinedButton(
            onClick = onClick,
            modifier = sized,
            enabled = enabled,
            shape = shape,
            contentPadding = padding,
            border = BorderStroke(1.dp, colors.hairline),
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = colors.textPrimary,
                disabledContentColor = colors.textTertiary,
            ),
        ) { content() }
        FfButtonStyle.Ghost -> TextButton(
            onClick = onClick,
            modifier = sized,
            enabled = enabled,
            shape = shape,
            contentPadding = padding,
            colors = ButtonDefaults.textButtonColors(
                contentColor = colors.textPrimary,
                disabledContentColor = colors.textTertiary,
            ),
        ) { content() }
    }
}
