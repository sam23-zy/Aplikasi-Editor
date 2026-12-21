package com.frameflow.studio.feature.editor

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.frameflow.studio.core.designsystem.component.FfTextFieldDialog

/** Asks for a new project name; a blank name cannot be confirmed. */
@Composable
internal fun RenameDialog(name: String, onRename: (String) -> Unit, onDismiss: () -> Unit) {
    FfTextFieldDialog(
        title = stringResource(R.string.editor_rename_title),
        initialValue = name,
        confirmLabel = stringResource(R.string.editor_rename_confirm),
        dismissLabel = stringResource(R.string.editor_cancel),
        onConfirm = onRename,
        onDismiss = onDismiss,
    )
}
