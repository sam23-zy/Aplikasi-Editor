package com.frameflow.studio.feature.editor

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.frameflow.studio.core.designsystem.component.FfTextFieldDialog
import com.frameflow.studio.core.model.Template

/**
 * Asks for the name of a template made of the project, and says what the template keeps and what
 * it leaves out: the person's own media and music. A blank name cannot be saved.
 */
@Composable
internal fun SaveAsTemplateDialog(dialog: SaveTemplateDialog, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    val note = stringResource(R.string.editor_save_template_note)
    val many = stringResource(R.string.editor_save_template_many)
    FfTextFieldDialog(
        title = stringResource(R.string.editor_menu_save_template),
        initialValue = dialog.name,
        confirmLabel = stringResource(R.string.editor_save_template_save),
        dismissLabel = stringResource(R.string.editor_cancel),
        onConfirm = onSave,
        onDismiss = onDismiss,
        maxLength = Template.MAX_NAME,
        helper = if (dialog.tooMany) "$note\n\n$many" else note,
        label = stringResource(R.string.editor_save_template_name),
    )
}
