package com.frameflow.studio.feature.editor.color

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.frameflow.studio.core.data.looks.LookLibrary
import com.frameflow.studio.core.designsystem.component.FfTextFieldDialog
import com.frameflow.studio.feature.editor.R

/** Asks for the name of a look or preset: a new one, or a new name for one that has [initial]. */
@Composable
internal fun NameDialog(title: String, initial: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    FfTextFieldDialog(
        title = title,
        initialValue = initial,
        confirmLabel = stringResource(R.string.editor_save),
        dismissLabel = stringResource(R.string.editor_cancel),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        maxLength = LookLibrary.MAX_NAME,
    )
}
