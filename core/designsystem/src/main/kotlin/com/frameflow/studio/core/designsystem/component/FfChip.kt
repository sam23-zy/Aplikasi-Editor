package com.frameflow.studio.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.theme.FfColors
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme

/**
 * A filter chip. Selected chips are filled with a neutral surface, never with colour. [fontFamily]
 * shows its label in a face of its own, as a font's name is; [onLongClick] offers more for it.
 */
@Composable
fun FfChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    count: Int? = null,
    fontFamily: FontFamily? = null,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
) {
    val colors = FrameflowTheme.colors.chipColors(selected)
    val shape = FrameflowTheme.shapes.small
    Row(
        modifier = modifier
            .clip(shape)
            .background(colors.background)
            .border(1.dp, colors.border, shape)
            .then(
                if (onLongClick == null) {
                    Modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                } else {
                    Modifier
                        .semantics { this.selected = selected }
                        .combinedClickable(role = Role.RadioButton, onLongClickLabel = onLongClickLabel, onLongClick = onLongClick, onClick = onClick)
                },
            )
            .heightIn(min = 34.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = FrameflowTheme.typography.label,
            color = colors.label,
            fontFamily = fontFamily,
            maxLines = 1,
        )
        if (count != null) {
            Spacer(Modifier.width(6.dp))
            Text(
                text = count.toString(),
                style = FrameflowTheme.typography.numeric,
                color = colors.count,
            )
        }
    }
}

internal data class ChipColors(val background: Color, val border: Color, val label: Color, val count: Color)

/** A chip's colours; an unselected chip is transparent on the canvas. */
internal fun FfColors.chipColors(selected: Boolean): ChipColors = if (selected) {
    ChipColors(background = surface3, border = surface3, label = textPrimary, count = textSecondary)
} else {
    ChipColors(background = Color.Transparent, border = hairline, label = textSecondary, count = textSecondary)
}
