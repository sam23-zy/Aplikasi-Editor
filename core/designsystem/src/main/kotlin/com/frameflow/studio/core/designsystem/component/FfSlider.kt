package com.frameflow.studio.core.designsystem.component

import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme

/**
 * A slider in the app's colours. [onValueChange] follows the finger; [onValueChangeFinished] fires
 * on release, which is where an edit is committed. [valueText] is the value as TalkBack reads it.
 */
@Composable
fun FfSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    valueText: String? = null,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    onValueChangeFinished: (() -> Unit)? = null,
    enabled: Boolean = true,
) {
    val colors = FrameflowTheme.colors
    Slider(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.semantics {
            this.contentDescription = contentDescription
            if (valueText != null) stateDescription = valueText
        },
        enabled = enabled,
        valueRange = valueRange,
        onValueChangeFinished = onValueChangeFinished,
        colors = SliderDefaults.colors(
            thumbColor = colors.textPrimary,
            activeTrackColor = colors.accent,
            inactiveTrackColor = colors.surface3,
            disabledThumbColor = colors.textTertiary,
            disabledActiveTrackColor = colors.textTertiary,
            disabledInactiveTrackColor = colors.surface2,
        ),
    )
}
