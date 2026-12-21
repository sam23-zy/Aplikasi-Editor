package com.frameflow.studio.feature.projects

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.component.FfConfirmDialog
import com.frameflow.studio.core.designsystem.component.FfEmptyState
import com.frameflow.studio.core.designsystem.component.FfIconButton
import com.frameflow.studio.core.designsystem.component.FfListRow
import com.frameflow.studio.core.designsystem.component.FfSnackbarHost
import com.frameflow.studio.core.designsystem.component.FfTopBar
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.ui.ProjectThumbnail
import kotlinx.coroutines.launch

/** Recently deleted, bound to its [TrashViewModel]. */
@Composable
internal fun TrashScreen(viewModel: TrashViewModel, onBack: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.effects.collect { effect ->
                val text = when (effect) {
                    is TrashEffect.Restored -> resources.getString(R.string.trash_restored, effect.name)
                    TrashEffect.Failed -> resources.getString(R.string.trash_failed)
                }
                snackbar.currentSnackbarData?.dismiss()
                launch { snackbar.showSnackbar(text) }
            }
        }
    }
    TrashContent(
        state = state,
        snackbar = snackbar,
        onBack = onBack,
        onRestore = viewModel::restore,
        onDeleteForever = viewModel::deleteForever,
        onEmptyTrash = viewModel::emptyTrash,
    )
}

/** Recently deleted as a function of its state. Deleting for good always asks first. */
@Composable
internal fun TrashContent(
    state: TrashUiState,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onRestore: (projectId: String) -> Unit,
    onDeleteForever: (projectId: String) -> Unit,
    onEmptyTrash: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FrameflowTheme.colors
    val spacing = FrameflowTheme.spacing
    var confirmDelete by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmDeleteAll by rememberSaveable { mutableStateOf(false) }

    Box(modifier.fillMaxSize().background(colors.canvas)) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        ) {
            FfTopBar(title = stringResource(R.string.trash_title), onBack = onBack) {
                if (state.items.isNotEmpty()) {
                    FfButton(
                        text = stringResource(R.string.trash_delete_all),
                        onClick = { confirmDeleteAll = true },
                        style = FfButtonStyle.Ghost,
                        compact = true,
                    )
                }
            }
            when {
                !state.loaded -> Unit
                state.items.isEmpty() -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    FfEmptyState(
                        icon = FfIcons.Delete,
                        title = stringResource(R.string.trash_nothing_title),
                        message = pluralStringResource(R.plurals.trash_nothing_message, TRASH_RETENTION_DAYS, TRASH_RETENTION_DAYS),
                    )
                }
                else -> LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + spacing.xl,
                    ),
                ) {
                    item(contentType = "note") {
                        Text(
                            text = pluralStringResource(R.plurals.trash_retention, TRASH_RETENTION_DAYS, TRASH_RETENTION_DAYS),
                            modifier = Modifier.padding(horizontal = spacing.screen, vertical = spacing.sm),
                            style = FrameflowTheme.typography.bodySmall,
                            color = colors.textSecondary,
                        )
                    }
                    items(state.items, key = { it.project.id }, contentType = { "project" }) { item ->
                        TrashRow(
                            item = item,
                            onRestore = { onRestore(item.project.id) },
                            onDeleteForever = { confirmDelete = item.project.id },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        }
        FfSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars))
    }

    confirmDelete?.let { id -> state.items.firstOrNull { it.project.id == id } }?.let { item ->
        FfConfirmDialog(
            title = stringResource(R.string.trash_delete_forever_title, item.project.name),
            confirmLabel = stringResource(R.string.trash_delete),
            dismissLabel = stringResource(R.string.trash_cancel),
            onConfirm = {
                confirmDelete = null
                onDeleteForever(item.project.id)
            },
            onDismiss = { confirmDelete = null },
            message = stringResource(R.string.trash_cannot_undo),
            destructive = true,
        )
    }
    if (confirmDeleteAll && state.items.isNotEmpty()) {
        val count = state.items.size
        FfConfirmDialog(
            title = pluralStringResource(R.plurals.trash_delete_all_title, count, count),
            confirmLabel = stringResource(R.string.trash_delete_all),
            dismissLabel = stringResource(R.string.trash_cancel),
            onConfirm = {
                confirmDeleteAll = false
                onEmptyTrash()
            },
            onDismiss = { confirmDeleteAll = false },
            message = stringResource(R.string.trash_cannot_undo),
            destructive = true,
        )
    }
}

@Composable
private fun TrashRow(item: TrashItem, onRestore: () -> Unit, onDeleteForever: () -> Unit, modifier: Modifier = Modifier) {
    val project = item.project
    FfListRow(
        title = project.name,
        modifier = modifier,
        subtitle = if (item.daysLeft > 0) {
            pluralStringResource(R.plurals.trash_days_left, item.daysLeft, item.daysLeft)
        } else {
            stringResource(R.string.trash_deletes_today)
        },
        leading = { ProjectThumbnail(project.thumbnailPath, project.type, Modifier.size(48.dp)) },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FfButton(
                    text = stringResource(R.string.trash_restore),
                    onClick = onRestore,
                    style = FfButtonStyle.Secondary,
                    compact = true,
                )
                FfIconButton(
                    icon = FfIcons.DeleteForever,
                    contentDescription = stringResource(R.string.trash_cd_delete_forever, project.name),
                    onClick = onDeleteForever,
                    tint = FrameflowTheme.colors.textSecondary,
                )
            }
        },
    )
}
