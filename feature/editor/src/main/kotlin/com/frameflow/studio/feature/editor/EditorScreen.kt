package com.frameflow.studio.feature.editor

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.Player
import com.frameflow.studio.core.data.project.SaveState
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.component.FfDivider
import com.frameflow.studio.core.designsystem.component.FfEmptyState
import com.frameflow.studio.core.designsystem.component.FfIconButton
import com.frameflow.studio.core.designsystem.component.FfSnackbarHost
import com.frameflow.studio.core.designsystem.component.FfSpinner
import com.frameflow.studio.core.designsystem.component.FfTopBar
import com.frameflow.studio.core.designsystem.icon.FfIcon
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectType
import kotlinx.coroutines.launch

/** The project workspace, bound to its [EditorViewModel]. */
@Composable
internal fun EditorScreen(
    viewModel: EditorViewModel,
    onBack: () -> Unit,
    onAddMedia: () -> Unit,
    onRelink: (assetId: String, kind: MediaKind) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val preview by viewModel.previewPlayer.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val lifecycleOwner = LocalLifecycleOwner.current

    LifecycleStartEffect(viewModel) {
        viewModel.onStart()
        onStopOrDispose { viewModel.onStop() }
    }

    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.effects.collect { effect ->
                // A newer message replaces the one showing, so Undo always means the latest removal.
                snackbar.currentSnackbarData?.dismiss()
                launch {
                    when (effect) {
                        is EditorEffect.ClipRemoved -> {
                            val result = snackbar.showSnackbar(
                                message = resources.getString(R.string.editor_clip_removed),
                                actionLabel = resources.getString(R.string.editor_undo),
                                duration = SnackbarDuration.Short,
                            )
                            if (result == SnackbarResult.ActionPerformed) viewModel.undoRemove()
                        }
                        is EditorEffect.ShowMessage -> snackbar.showSnackbar(effect.message.text(resources))
                    }
                }
            }
        }
    }

    EditorContent(
        state = state,
        player = preview?.player,
        snackbar = snackbar,
        onBack = onBack,
        onRename = viewModel::rename,
        onRetrySave = viewModel::retrySave,
        onDismissRecovered = viewModel::dismissRecovered,
        onTogglePlay = viewModel::togglePlay,
        onSeek = viewModel::seekTo,
        onSelectClip = viewModel::selectClip,
        onRemoveClip = viewModel::removeClip,
        onAddMedia = onAddMedia,
        onRelink = onRelink,
        onOpenHistory = viewModel::loadHistory,
        onRestoreVersion = viewModel::restoreVersion,
    )
}

/** The workspace for [state]; [player] is the preview's player, null where there is none. */
@Composable
internal fun EditorContent(
    state: EditorUiState,
    player: Player?,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onRename: (String) -> Unit,
    onRetrySave: () -> Unit,
    onDismissRecovered: () -> Unit,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onSelectClip: (String?) -> Unit,
    onRemoveClip: (String) -> Unit,
    onAddMedia: () -> Unit,
    onRelink: (assetId: String, kind: MediaKind) -> Unit,
    onOpenHistory: () -> Unit,
    onRestoreVersion: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var renaming by rememberSaveable { mutableStateOf(false) }
    var historyOpen by rememberSaveable { mutableStateOf(false) }
    val ready = state.status == EditorStatus.READY

    Box(
        modifier
            .fillMaxSize()
            .background(FrameflowTheme.colors.canvas),
    ) {
        Column(Modifier.fillMaxSize()) {
            EditorTopBar(
                state = state,
                onBack = onBack,
                onRename = { renaming = true },
                onRetrySave = onRetrySave,
                onOpenHistory = { historyOpen = true },
            )
            when (state.status) {
                EditorStatus.LOADING -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { FfSpinner() }
                EditorStatus.UNAVAILABLE -> FfEmptyState(
                    icon = FfIcons.Warning,
                    title = stringResource(R.string.editor_unavailable_title),
                    message = stringResource(R.string.editor_unavailable_message),
                    actionLabel = stringResource(R.string.editor_go_back),
                    onAction = onBack,
                    modifier = Modifier.fillMaxSize(),
                )
                EditorStatus.READY -> {
                    if (state.recovered) RecoveredNotice(onDismissRecovered)
                    if (state.type == ProjectType.PHOTO) {
                        PhotoWorkspace(
                            photo = state.photo,
                            onRelink = onRelink,
                            modifier = Modifier
                                .weight(1f)
                                .navigationBarsPadding(),
                        )
                    } else {
                        VideoWorkspace(
                            state = state,
                            player = player,
                            onTogglePlay = onTogglePlay,
                            onSeek = onSeek,
                            onSelectClip = onSelectClip,
                            onRemoveClip = onRemoveClip,
                            onAddMedia = onAddMedia,
                            onRelink = onRelink,
                            modifier = Modifier
                                .weight(1f)
                                .navigationBarsPadding(),
                        )
                    }
                }
            }
        }
        FfSnackbarHost(
            snackbar,
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding(),
        )
    }

    if (renaming && ready) {
        RenameDialog(
            name = state.name,
            onRename = {
                renaming = false
                onRename(it)
            },
            onDismiss = { renaming = false },
        )
    }
    if (historyOpen && ready) {
        // Read the versions whenever the sheet appears, including after the app was recreated.
        LaunchedEffect(Unit) { onOpenHistory() }
        VersionHistorySheet(
            versions = state.history,
            onRestore = {
                historyOpen = false
                onRestoreVersion(it)
            },
            onDismiss = { historyOpen = false },
        )
    }
}

@Composable
private fun EditorTopBar(
    state: EditorUiState,
    onBack: () -> Unit,
    onRename: () -> Unit,
    onRetrySave: () -> Unit,
    onOpenHistory: () -> Unit,
) {
    val ready = state.status == EditorStatus.READY
    FfTopBar(
        title = null,
        onBack = onBack,
        titleContent = {
            if (ready) {
                Column {
                    Text(
                        text = state.name,
                        modifier = Modifier.clickable(
                            onClickLabel = stringResource(R.string.editor_menu_rename),
                            role = Role.Button,
                            onClick = onRename,
                        ),
                        style = FrameflowTheme.typography.bodyStrong,
                        color = FrameflowTheme.colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    SaveHint(state.saveState, onRetrySave)
                }
            }
        },
        actions = {
            if (ready) {
                var menuOpen by remember { mutableStateOf(false) }
                Box {
                    FfIconButton(FfIcons.More, stringResource(R.string.editor_more), onClick = { menuOpen = true })
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        containerColor = FrameflowTheme.colors.surface2,
                        shape = FrameflowTheme.shapes.medium,
                    ) {
                        MenuItem(FfIcons.Edit, stringResource(R.string.editor_menu_rename)) {
                            menuOpen = false
                            onRename()
                        }
                        MenuItem(FfIcons.History, stringResource(R.string.editor_menu_history)) {
                            menuOpen = false
                            onOpenHistory()
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun MenuItem(icon: FfIcon, text: String, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text, style = FrameflowTheme.typography.body, color = FrameflowTheme.colors.textPrimary) },
        leadingIcon = {
            FfIconImage(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = FrameflowTheme.colors.textSecondary)
        },
        onClick = onClick,
    )
}

/** "Saved" / "Saving…", or "Not saved" with a retry when the last save failed. */
@Composable
private fun SaveHint(saveState: SaveState, onRetry: () -> Unit) {
    val colors = FrameflowTheme.colors
    val style = FrameflowTheme.typography.caption
    when (saveState) {
        SaveState.Saved -> Text(stringResource(R.string.editor_saved), style = style, color = colors.textTertiary)
        SaveState.Pending, SaveState.Saving ->
            Text(stringResource(R.string.editor_saving), style = style, color = colors.textTertiary)
        SaveState.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.editor_not_saved), style = style, color = colors.danger)
            Spacer(Modifier.width(FrameflowTheme.spacing.sm))
            Text(
                text = stringResource(R.string.editor_retry),
                modifier = Modifier.clickable(role = Role.Button, onClick = onRetry),
                style = style,
                color = colors.textPrimary,
            )
        }
    }
}

/** Says the project was rebuilt from a backup because its latest save could not be read. */
@Composable
private fun RecoveredNotice(onDismiss: () -> Unit) {
    val colors = FrameflowTheme.colors
    val spacing = FrameflowTheme.spacing
    Column(Modifier.background(colors.surface1)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = spacing.screen, end = spacing.sm, top = spacing.xs, bottom = spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            FfIconImage(FfIcons.Info, contentDescription = null, modifier = Modifier.size(18.dp), tint = colors.textSecondary)
            Text(
                text = stringResource(R.string.editor_recovered),
                modifier = Modifier.weight(1f),
                style = FrameflowTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
            FfButton(
                text = stringResource(R.string.editor_dismiss),
                onClick = onDismiss,
                style = FfButtonStyle.Ghost,
                compact = true,
            )
        }
        FfDivider()
    }
}

@Composable
private fun VideoWorkspace(
    state: EditorUiState,
    player: Player?,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onSelectClip: (String?) -> Unit,
    onRemoveClip: (String) -> Unit,
    onAddMedia: () -> Unit,
    onRelink: (assetId: String, kind: MediaKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        if (state.isEmpty) {
            FfEmptyState(
                icon = FfIcons.Movie,
                title = stringResource(R.string.editor_empty_title),
                message = stringResource(R.string.editor_empty_message),
                actionLabel = stringResource(R.string.editor_add_media),
                onAction = onAddMedia,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )
        } else {
            PreviewSurface(
                player = player,
                aspect = state.aspect,
                frameRate = state.frameRate,
                preview = state.preview,
                canPlay = state.canPlay,
                onTogglePlay = onTogglePlay,
                onSeek = onSeek,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )
        }
        FfDivider()
        ClipStrip(
            clips = state.clips,
            selectedClipId = state.selectedClipId,
            onSelectClip = onSelectClip,
            onAddMedia = onAddMedia,
        )
        state.selectedClip?.let { clip ->
            SelectedClipBar(
                clip = clip,
                position = state.clips.indexOf(clip) + 1,
                onRelink = { onRelink(clip.assetId, clip.kind) },
                onRemove = { onRemoveClip(clip.id) },
            )
        }
    }
}

private fun EditorMessage.text(resources: Resources): String = when (this) {
    is EditorMessage.ItemsSkipped -> resources.getQuantityString(R.plurals.editor_items_skipped, count, count)
    EditorMessage.VersionRestored -> resources.getString(R.string.editor_version_restored)
    EditorMessage.RestoreFailed -> resources.getString(R.string.editor_restore_failed)
}
