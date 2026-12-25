package com.frameflow.studio.core.ui.cloud

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.maxLengthReject
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.ui.R

/** Longest entry the field takes; a key past the rule is refused when saved rather than cut short. */
private const val FIELD_MAX = 1024

/**
 * A hidden field for [provider]'s key, never filled with the saved one. It shows only dots, cannot
 * be copied from, and is not kept in the saved screen state. [refused] says the last try broke the
 * key rule. Save hands over what was typed; the caller trims and checks it.
 */
@Composable
fun KeyEntryDialog(provider: AiProviderId, refused: Boolean, onSave: (String) -> Unit, onCancel: () -> Unit) {
    val colors = FrameflowTheme.colors
    val field = remember { TextFieldState() }
    val text = field.text.toString()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val label = stringResource(R.string.cloud_key_field)
    val refusal = if (refused) stringResource(R.string.cloud_key_refused) else null
    val canSave = text.isNotBlank()
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = colors.surface2,
        shape = FrameflowTheme.shapes.large,
        title = {
            Text(
                stringResource(R.string.cloud_key_title, provider.displayName),
                style = FrameflowTheme.typography.heading,
                color = colors.textPrimary,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // The field says its own name to accessibility services.
                Text(label, Modifier.clearAndSetSemantics {}, style = FrameflowTheme.typography.bodySmall, color = colors.textSecondary)
                BasicSecureTextField(
                    state = field,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focus)
                        .semantics {
                            contentDescription = label
                            if (refusal != null) error(refusal)
                        }
                        .background(colors.surface1, FrameflowTheme.shapes.medium)
                        .border(1.dp, colors.hairline, FrameflowTheme.shapes.medium)
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    inputTransformation = InputTransformation.maxLengthReject(FIELD_MAX),
                    textStyle = FrameflowTheme.typography.body.copy(color = colors.textPrimary),
                    keyboardOptions = KeyboardOptions(
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                    onKeyboardAction = { if (canSave) onSave(field.text.toString()) },
                    cursorBrush = SolidColor(colors.textPrimary),
                    textObfuscationMode = TextObfuscationMode.Hidden,
                )
                Text(stringResource(R.string.cloud_key_note), style = FrameflowTheme.typography.bodySmall, color = colors.textTertiary)
                if (refusal != null) {
                    Text(
                        text = refusal,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        style = FrameflowTheme.typography.bodySmall,
                        color = colors.danger,
                    )
                }
            }
        },
        confirmButton = {
            FfButton(text = stringResource(R.string.cloud_key_save), onClick = { onSave(field.text.toString()) }, enabled = canSave, compact = true)
        },
        dismissButton = {
            FfButton(text = stringResource(R.string.cloud_cancel), onClick = onCancel, style = FfButtonStyle.Ghost, compact = true)
        },
    )
}
