package com.frameflow.studio.feature.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme

/** A single choice from [options]; picking one applies it and closes, Cancel changes nothing. */
@Composable
internal fun <T> ChoiceDialog(
    title: String,
    options: List<T>,
    selected: T?,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = FrameflowTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface2,
        shape = FrameflowTheme.shapes.large,
        title = { Text(title, style = FrameflowTheme.typography.heading, color = colors.textPrimary) },
        text = {
            Column(Modifier.selectableGroup().verticalScroll(rememberScrollState())) {
                options.forEach { option ->
                    val isSelected = option == selected
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onSelect(option) }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = null,
                            colors = RadioButtonDefaults.colors(
                                selectedColor = colors.textPrimary,
                                unselectedColor = colors.textTertiary,
                            ),
                        )
                        Text(
                            text = label(option),
                            modifier = Modifier.padding(start = 16.dp),
                            style = FrameflowTheme.typography.body,
                            color = colors.textPrimary,
                        )
                    }
                }
            }
        },
        confirmButton = {
            FfButton(text = stringResource(R.string.settings_cancel), onClick = onDismiss, style = FfButtonStyle.Ghost, compact = true)
        },
    )
}
