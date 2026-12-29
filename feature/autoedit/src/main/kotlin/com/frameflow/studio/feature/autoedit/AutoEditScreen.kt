package com.frameflow.studio.feature.autoedit

import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.frameflow.studio.core.autoedit.plan.AutoEditStyle
import com.frameflow.studio.core.autoedit.plan.Intensity
import com.frameflow.studio.core.autoedit.plan.ItemOrder
import com.frameflow.studio.core.autoedit.plan.MusicChoice
import com.frameflow.studio.core.autoedit.plan.TransitionSet
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.component.FfEmptyState
import com.frameflow.studio.core.designsystem.component.FfIconButton
import com.frameflow.studio.core.designsystem.component.FfLinearProgress
import com.frameflow.studio.core.designsystem.component.FfSnackbarHost
import com.frameflow.studio.core.designsystem.component.FfTopBar
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.AspectRatio
import java.time.LocalDate
import kotlinx.coroutines.launch

/** Everything the Auto Edit screen can ask for; [AutoEditViewModel] answers in the app. */
internal data class AutoEditActions(
    val onBack: () -> Unit,
    val selectStyle: (AutoEditStyle) -> Unit,
    val setDuration: (Int?) -> Unit,
    val setMusic: (MusicChoice) -> Unit,
    val pickFromPhone: () -> Unit,
    val setAspect: (AspectChoice) -> Unit,
    val setTransitions: (TransitionSet) -> Unit,
    val setIntensity: (Intensity) -> Unit,
    val setOriginalSound: (Boolean) -> Unit,
    val setOrder: (ItemOrder) -> Unit,
    val setTitle: (String) -> Unit,
    val shuffle: () -> Unit,
    val togglePlay: () -> Unit,
    val seekTo: (Long) -> Unit,
    val edit: (fallbackName: String) -> Unit,
    val export: (fallbackName: String) -> Unit,
)

/** The Auto Edit screen (design §7): its state, its one-off effects and its messages. */
@Composable
internal fun AutoEditScreen(
    viewModel: AutoEditViewModel,
    onBack: () -> Unit,
    onOpenEditor: (projectId: String) -> Unit,
    onOpenExport: (projectId: String) -> Unit,
    onPickMusic: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val player by viewModel.player.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val musicFailed = stringResource(R.string.auto_edit_music_failed)
    val saveFailed = stringResource(R.string.auto_edit_save_failed)
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is AutoEditEffect.OpenEditor -> onOpenEditor(effect.projectId)
                is AutoEditEffect.OpenExport -> onOpenExport(effect.projectId)
                AutoEditEffect.PickMusic -> onPickMusic()
                // Shown aside, so a message never holds up what comes after it.
                is AutoEditEffect.ShowMessage -> scope.launch {
                    snackbar.showSnackbar(
                        when (effect.message) {
                            AutoEditMessage.MUSIC_FAILED -> musicFailed
                            AutoEditMessage.SAVE_FAILED -> saveFailed
                        },
                    )
                }
            }
        }
    }
    LifecycleStartEffect(viewModel) {
        viewModel.onStart()
        onStopOrDispose { viewModel.onStop() }
    }
    KeepScreenOnWhile(state.isPlaying, LocalView.current)
    val actions = remember(viewModel, onBack) {
        AutoEditActions(
            onBack = onBack,
            selectStyle = viewModel::selectStyle,
            setDuration = viewModel::setDuration,
            setMusic = viewModel::setMusic,
            pickFromPhone = viewModel::pickFromPhone,
            setAspect = viewModel::setAspect,
            setTransitions = viewModel::setTransitions,
            setIntensity = viewModel::setIntensity,
            setOriginalSound = viewModel::setOriginalSound,
            setOrder = viewModel::setOrder,
            setTitle = viewModel::setTitle,
            shuffle = viewModel::shuffle,
            togglePlay = viewModel::togglePlay,
            seekTo = viewModel::seekTo,
            edit = viewModel::edit,
            export = viewModel::export,
        )
    }
    Box(Modifier.fillMaxSize()) {
        AutoEditContent(state = state, player = player, actions = actions)
        FfSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 80.dp))
    }
}

/** The screen for [state]; [player] shows the preview, null while there is nothing to play. */
@Composable
internal fun AutoEditContent(state: AutoEditUiState, player: Player?, actions: AutoEditActions) {
    var sheet by rememberSaveable { mutableStateOf<OptionSheet?>(null) }
    Column(
        Modifier
            .fillMaxSize()
            .background(FrameflowTheme.colors.canvas),
    ) {
        FfTopBar(
            title = stringResource(R.string.auto_edit_title),
            onBack = actions.onBack,
            actions = {
                if (state.stage == AutoEditStage.Ready) {
                    FfIconButton(
                        icon = FfIcons.Refresh,
                        contentDescription = stringResource(R.string.auto_edit_shuffle),
                        onClick = actions.shuffle,
                        modifier = Modifier.testTag("auto_edit_shuffle"),
                        enabled = !state.saving,
                    )
                }
            },
        )
        when (val stage = state.stage) {
            is AutoEditStage.Looking -> LookingProgress(stage.done, stage.total, onCancel = actions.onBack)
            AutoEditStage.NothingReadable -> FfEmptyState(
                icon = FfIcons.Warning,
                title = stringResource(R.string.auto_edit_nothing_readable),
                message = stringResource(R.string.auto_edit_nothing_readable_message),
                actionLabel = stringResource(R.string.auto_edit_back),
                onAction = actions.onBack,
                modifier = Modifier.fillMaxSize(),
            )
            AutoEditStage.Ready -> Ready(state, player, actions, onOpen = { sheet = it })
        }
    }
    if (state.stage == AutoEditStage.Ready) OptionSheets(sheet, state, actions, onDismiss = { sheet = null })
}

/** "Looking through 3 of 8", a bar, a note that nothing leaves the phone, and Cancel. */
@Composable
internal fun LookingProgress(done: Int, total: Int, onCancel: () -> Unit) {
    val colors = FrameflowTheme.colors
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = FrameflowTheme.spacing.screen),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.auto_edit_looking, done, total),
            style = FrameflowTheme.typography.bodyStrong,
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(FrameflowTheme.spacing.md))
        FfLinearProgress(
            progress = if (total > 0) done.toFloat() / total else 0f,
            modifier = Modifier.testTag("auto_edit_progress"),
        )
        Spacer(Modifier.height(FrameflowTheme.spacing.md))
        Text(
            text = stringResource(R.string.auto_edit_looking_note),
            style = FrameflowTheme.typography.bodySmall,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(FrameflowTheme.spacing.xl))
        FfButton(
            text = stringResource(R.string.auto_edit_cancel),
            onClick = onCancel,
            style = FfButtonStyle.Outline,
            modifier = Modifier.testTag("auto_edit_cancel"),
        )
    }
}

@Composable
private fun Ready(state: AutoEditUiState, player: Player?, actions: AutoEditActions, onOpen: (OptionSheet) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // The preview keeps its place above the options, so every change is seen as it plays.
        val previewHeight = maxHeight * PREVIEW_SHARE
        Column(Modifier.fillMaxSize()) {
            EditPreview(
                frame = state.summary?.frame ?: AspectRatio.Landscape16x9,
                player = player,
                isPlaying = state.isPlaying,
                waiting = state.musicStatus == MusicStatus.PREPARING || state.musicStatus == MusicStatus.FINDING_BEAT,
                onTogglePlay = actions.togglePlay,
                modifier = Modifier.fillMaxWidth().height(previewHeight),
            )
            Spacer(Modifier.height(FrameflowTheme.spacing.sm))
            PlaybackBar(state.positionUs, state.durationUs, actions.seekTo)
            state.summary?.let { summary ->
                Text(
                    text = summaryText(summary),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = FrameflowTheme.spacing.screen),
                    style = FrameflowTheme.typography.bodySmall,
                    color = FrameflowTheme.colors.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(FrameflowTheme.spacing.md))
            StyleRow(state.options.style, actions.selectStyle)
            Spacer(Modifier.height(FrameflowTheme.spacing.sm))
            OptionsList(state, actions, onOpen, Modifier.weight(1f))
            val style = stringResource(state.options.style.label)
            val template = stringResource(R.string.auto_edit_fallback_name)
            val locale = LocalConfiguration.current.locales[0]
            val name = { fallbackName(template, style, LocalDate.now(), locale) }
            SaveButtons(
                saving = state.saving,
                onEdit = { actions.edit(name()) },
                onExport = { actions.export(name()) },
                ready = state.summary != null,
            )
        }
    }
}

/** Edit and Export, held until the edit is [ready] and while it is [saving]. */
@Composable
internal fun SaveButtons(saving: Boolean, onEdit: () -> Unit, onExport: () -> Unit, ready: Boolean = true) {
    val enabled = ready && !saving
    Row(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = FrameflowTheme.spacing.screen, vertical = FrameflowTheme.spacing.md),
        horizontalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.md),
    ) {
        FfButton(
            text = stringResource(R.string.auto_edit_edit),
            onClick = onEdit,
            modifier = Modifier.weight(1f).testTag("auto_edit_edit"),
            style = FfButtonStyle.Secondary,
            enabled = enabled,
        )
        FfButton(
            text = stringResource(R.string.auto_edit_export),
            onClick = onExport,
            modifier = Modifier.weight(1f).testTag("auto_edit_export"),
            enabled = enabled,
        )
    }
}

/** Playback keeps the screen awake; pausing lets it sleep again. */
@Composable
internal fun KeepScreenOnWhile(active: Boolean, view: View) {
    DisposableEffect(view, active) {
        view.keepScreenOn = active
        onDispose { view.keepScreenOn = false }
    }
}

/** How much of the screen's height the preview may take. */
private const val PREVIEW_SHARE = 0.4f
