package com.frameflow.studio.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.maxLengthReject
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme

/** A yes/no question. [destructive] colours the confirm action with the danger colour. */
@Composable
fun FfConfirmDialog(
    title: String,
    confirmLabel: String,
    dismissLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    message: String? = null,
    destructive: Boolean = false,
) {
    val colors = FrameflowTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface2,
        shape = FrameflowTheme.shapes.large,
        title = { Text(title, style = FrameflowTheme.typography.heading, color = colors.textPrimary) },
        text = message?.let { { Text(it, style = FrameflowTheme.typography.body, color = colors.textSecondary) } },
        confirmButton = {
            FfButton(
                text = confirmLabel,
                onClick = onConfirm,
                style = if (destructive) FfButtonStyle.Danger else FfButtonStyle.Primary,
                compact = true,
            )
        },
        dismissButton = {
            FfButton(text = dismissLabel, onClick = onDismiss, style = FfButtonStyle.Ghost, compact = true)
        },
    )
}

/**
 * Single-line text input (rename and similar). The text starts fully
 * selected; confirm is disabled while [isValid] is false.
 */
@Composable
fun FfTextFieldDialog(
    title: String,
    initialValue: String,
    confirmLabel: String,
    dismissLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    isValid: (String) -> Boolean = { it.isNotBlank() },
    maxLength: Int = 80,
) {
    val colors = FrameflowTheme.colors
    val state = rememberTextFieldState(initialValue, initialSelection = TextRange(0, initialValue.length))
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val valid = isValid(state.text.toString())
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface2,
        shape = FrameflowTheme.shapes.large,
        title = { Text(title, style = FrameflowTheme.typography.heading, color = colors.textPrimary) },
        text = {
            BasicTextField(
                state = state,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus)
                    .background(colors.surface1, FrameflowTheme.shapes.medium)
                    .border(1.dp, colors.hairline, FrameflowTheme.shapes.medium)
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                inputTransformation = InputTransformation.maxLengthReject(maxLength),
                lineLimits = TextFieldLineLimits.SingleLine,
                textStyle = FrameflowTheme.typography.body.copy(color = colors.textPrimary),
                cursorBrush = SolidColor(colors.textPrimary),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Done,
                ),
                onKeyboardAction = { if (valid) onConfirm(state.text.toString().trim()) },
            )
        },
        confirmButton = {
            FfButton(
                text = confirmLabel,
                onClick = { onConfirm(state.text.toString().trim()) },
                enabled = valid,
                compact = true,
            )
        },
        dismissButton = {
            FfButton(text = dismissLabel, onClick = onDismiss, style = FfButtonStyle.Ghost, compact = true)
        },
    )
}
