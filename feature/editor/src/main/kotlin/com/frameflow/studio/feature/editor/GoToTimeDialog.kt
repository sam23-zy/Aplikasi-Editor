package com.frameflow.studio.feature.editor

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import com.frameflow.studio.core.designsystem.component.FfTextFieldDialog
import com.frameflow.studio.core.model.TimeFormat

/**
 * Asks for a time as `mm:ss:ff`, `m:ss` or seconds (`12.5`), starting from the playhead's. Go stays
 * off, and the line under the field says why, until the text is a time.
 */
@Composable
internal fun GoToTimeDialog(playheadUs: Long, frameRate: Int, onGo: (String) -> Boolean, onDismiss: () -> Unit) {
    val invalid = stringResource(R.string.editor_go_to_time_invalid)
    FfTextFieldDialog(
        title = stringResource(R.string.editor_go_to_time),
        initialValue = TimeFormat.timecode(playheadUs, frameRate),
        confirmLabel = stringResource(R.string.editor_go),
        dismissLabel = stringResource(R.string.editor_cancel),
        onConfirm = { text -> if (onGo(text)) onDismiss() },
        onDismiss = onDismiss,
        isValid = { TimeFormat.parse(it, frameRate) != null },
        maxLength = 16,
        helper = stringResource(R.string.editor_go_to_time_hint),
        errorFor = { text -> invalid.takeIf { text.isNotBlank() && TimeFormat.parse(text, frameRate) == null } },
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Text,
            imeAction = ImeAction.Go,
        ),
    )
}
