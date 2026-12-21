package com.frameflow.studio.feature.projects

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import com.frameflow.studio.core.designsystem.component.FfBottomSheet
import com.frameflow.studio.core.designsystem.component.FfDivider
import com.frameflow.studio.core.designsystem.component.FfSheetItem
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ProjectSummary

/**
 * What can be done to one project. Every action closes the sheet first ([onDismiss] is not
 * called for them). Delete needs no confirmation: it goes to Recently deleted, with Undo.
 */
@Composable
internal fun ProjectMenu(
    project: ProjectSummary,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
) {
    val resources = LocalResources.current
    val details = remember(project) { project.details(resources, System.currentTimeMillis()) }
    FfBottomSheet(onDismiss = onDismiss, title = project.name, subtitle = details) {
        FfSheetItem(stringResource(R.string.projects_open), onOpen, icon = FfIcons.OpenInNew)
        FfSheetItem(stringResource(R.string.projects_rename), onRename, icon = FfIcons.Edit)
        FfSheetItem(stringResource(R.string.projects_duplicate), onDuplicate, icon = FfIcons.Duplicate)
        FfSheetItem(stringResource(R.string.projects_export), onExport, icon = FfIcons.Download)
        FfDivider(
            Modifier,
            startInset = FrameflowTheme.spacing.screen,
            endInset = FrameflowTheme.spacing.screen,
        )
        FfSheetItem(stringResource(R.string.projects_delete), onDelete, icon = FfIcons.Delete, destructive = true)
    }
}
