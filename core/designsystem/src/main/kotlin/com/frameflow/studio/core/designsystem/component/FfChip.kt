package com.frameflow.studio.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme

/** A filter chip. Selected chips are filled with a neutral surface, never with colour. */
@Composable
fun FfChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    count: Int? = null,
) {
    val colors = FrameflowTheme.colors
    val shape = FrameflowTheme.shapes.small
    Row(
        modifier = modifier
            .clip(shape)
            .background(if (selected) colors.surface3 else Color.Transparent)
            .border(1.dp, if (selected) colors.surface3 else colors.hairline, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 34.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = FrameflowTheme.typography.label,
            color = if (selected) colors.textPrimary else colors.textSecondary,
            maxLines = 1,
        )
        if (count != null) {
            Spacer(Modifier.width(6.dp))
            Text(
                text = count.toString(),
                style = FrameflowTheme.typography.numeric,
                color = colors.textTertiary,
            )
        }
    }
}
