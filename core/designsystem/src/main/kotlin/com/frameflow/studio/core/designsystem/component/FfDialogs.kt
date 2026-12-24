package com.frameflow.studio.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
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
 * A question with two answers: [primaryLabel] and [secondaryLabel] each answer it, while
 * [dismissLabel], backing out and tapping outside answer neither.
 */
@Composable
fun FfChoiceDialog(
    title: String,
    primaryLabel: String,
    secondaryLabel: String,
    dismissLabel: String,
    onPrimary: () -> Unit,
    onSecondary: () -> Unit,
    onDismiss: () -> Unit,
    message: String? = null,
) {
    val colors = FrameflowTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface2,
        shape = FrameflowTheme.shapes.large,
        title = { Text(title, style = FrameflowTheme.typography.heading, color = colors.textPrimary) },
        text = message?.let { { Text(it, style = FrameflowTheme.typography.body, color = colors.textSecondary) } },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.sm)) {
                FfButton(text = secondaryLabel, onClick = onSecondary, style = FfButtonStyle.Secondary, compact = true)
                FfButton(text = primaryLabel, onClick = onPrimary, style = FfButtonStyle.Primary, compact = true)
            }
        },
        dismissButton = {
            FfButton(text = dismissLabel, onClick = onDismiss, style = FfButtonStyle.Ghost, compact = true)
        },
    )
}

/**
 * Single-line text input (rename and similar). The text starts fully
 * selected; confirm is disabled while [isValid] is false. [label], when
 * given, names the field above it. Under the field, [errorFor] explains an
 * entry that cannot be taken, and [helper] says what to type while there is
 * nothing to explain.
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
    helper: String? = null,
    errorFor: (String) -> String? = { null },
    keyboardOptions: KeyboardOptions = KeyboardOptions(
        capitalization = KeyboardCapitalization.Sentences,
        imeAction = ImeAction.Done,
    ),
    label: String? = null,
) {
    val colors = FrameflowTheme.colors
    val state = rememberTextFieldState(initialValue, initialSelection = TextRange(0, initialValue.length))
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val text = state.text.toString()
    val valid = isValid(text)
    val error = errorFor(text)
    val note = error ?: helper
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface2,
        shape = FrameflowTheme.shapes.large,
        title = { Text(title, style = FrameflowTheme.typography.heading, color = colors.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (label != null) {
                    // The field says its own name to accessibility services.
                    Text(label, Modifier.clearAndSetSemantics {}, style = FrameflowTheme.typography.bodySmall, color = colors.textSecondary)
                }
                BasicTextField(
                    state = state,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focus)
                        .semantics {
                            if (label != null) contentDescription = label
                            if (error != null) error(error)
                        }
                        .background(colors.surface1, FrameflowTheme.shapes.medium)
                        .border(1.dp, colors.hairline, FrameflowTheme.shapes.medium)
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    inputTransformation = InputTransformation.maxLengthReject(maxLength),
                    lineLimits = TextFieldLineLimits.SingleLine,
                    textStyle = FrameflowTheme.typography.body.copy(color = colors.textPrimary),
                    cursorBrush = SolidColor(colors.textPrimary),
                    keyboardOptions = keyboardOptions,
                    onKeyboardAction = { if (valid) onConfirm(state.text.toString().trim()) },
                )
                if (note != null) {
                    Text(
                        text = note,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        style = FrameflowTheme.typography.bodySmall,
                        color = if (error != null) colors.danger else colors.textTertiary,
                    )
                }
            }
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
