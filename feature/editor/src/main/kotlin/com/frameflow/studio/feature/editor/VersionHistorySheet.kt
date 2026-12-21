package com.frameflow.studio.feature.editor

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.data.project.SnapshotInfo
import com.frameflow.studio.core.designsystem.component.FfBottomSheet
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.component.FfConfirmDialog
import com.frameflow.studio.core.designsystem.component.FfDivider
import com.frameflow.studio.core.designsystem.component.FfSpinner
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme

/**
 * The project's saved versions, newest first ([versions] is null while they are read).
 * Restoring asks first; the version it replaces stays in the list.
 */
@Composable
internal fun VersionHistorySheet(
    versions: List<SnapshotInfo>?,
    onRestore: (fileName: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var confirming by rememberSaveable { mutableStateOf<String?>(null) }
    val spacing = FrameflowTheme.spacing
    FfBottomSheet(
        onDismiss = onDismiss,
        title = stringResource(R.string.editor_history_title),
        subtitle = stringResource(R.string.editor_history_subtitle),
    ) {
        when {
            versions == null -> Box(
                Modifier
                    .fillMaxWidth()
                    .padding(spacing.xl),
                contentAlignment = Alignment.Center,
            ) { FfSpinner() }
            versions.isEmpty() -> Text(
                text = stringResource(R.string.editor_history_empty),
                modifier = Modifier.padding(horizontal = spacing.screen, vertical = spacing.xl),
                style = FrameflowTheme.typography.body,
                color = FrameflowTheme.colors.textSecondary,
            )
            else -> LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(versions, key = { it.fileName }) { version ->
                    VersionRow(version, onRestore = { confirming = version.fileName })
                    FfDivider(startInset = spacing.screen)
                }
            }
        }
    }
    confirming?.let { fileName ->
        FfConfirmDialog(
            title = stringResource(R.string.editor_restore_title),
            message = stringResource(R.string.editor_restore_message),
            confirmLabel = stringResource(R.string.editor_history_restore),
            dismissLabel = stringResource(R.string.editor_cancel),
            onConfirm = {
                confirming = null
                onRestore(fileName)
            },
            onDismiss = { confirming = null },
        )
    }
}

@Composable
private fun VersionRow(version: SnapshotInfo, onRestore: () -> Unit) {
    val context = LocalContext.current
    val spacing = FrameflowTheme.spacing
    val time = DateUtils.formatDateTime(
        context,
        version.createdAtMillis,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.screen, vertical = spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Column(Modifier.weight(1f)) {
            Text(text = time, style = FrameflowTheme.typography.body, color = FrameflowTheme.colors.textPrimary)
            Text(
                text = stringResource(reasonLabel(version.reason)),
                style = FrameflowTheme.typography.caption,
                color = FrameflowTheme.colors.textTertiary,
            )
        }
        FfButton(
            text = stringResource(R.string.editor_history_restore),
            onClick = onRestore,
            style = FfButtonStyle.Outline,
            compact = true,
        )
    }
}

/** What made the version, as the project store names it. */
private fun reasonLabel(reason: String): Int = when (reason) {
    "autosave" -> R.string.editor_reason_autosave
    "open" -> R.string.editor_reason_open
    "created" -> R.string.editor_reason_created
    "before-restore" -> R.string.editor_reason_before_restore
    "imported" -> R.string.editor_reason_imported
    else -> R.string.editor_reason_other
}
