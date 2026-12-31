package com.frameflow.studio.feature.autoedit

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.frameflow.studio.core.autoedit.ai.EditEngine
import com.frameflow.studio.core.autoedit.plan.AutoEditStyle
import com.frameflow.studio.core.autoedit.plan.MusicChoice
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.designsystem.component.FfConfirmDialog
import com.frameflow.studio.core.designsystem.component.FfEmptyState
import com.frameflow.studio.core.designsystem.component.FfSnackbarHost
import com.frameflow.studio.core.designsystem.component.FfTopBar
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudUse
import com.frameflow.studio.core.ui.cloud.ConsentDialog
import kotlinx.coroutines.launch

/** Everything the AI Auto Edit screen can ask for; [AiEditViewModel] answers in the app. */
internal data class AiEditActions(
    val back: () -> Unit,
    val confirmLeave: () -> Unit,
    val stay: () -> Unit,
    val setDescription: (String) -> Unit,
    val setEngine: (EditEngine) -> Unit,
    val setStyle: (AutoEditStyle?) -> Unit,
    val setAspect: (AspectChoice?) -> Unit,
    val setLength: (Int?) -> Unit,
    val setMusic: (MusicChoice?) -> Unit,
    val pickFromPhone: () -> Unit,
    val make: () -> Unit,
    val allow: () -> Unit,
    val refuse: () -> Unit,
    val cancel: () -> Unit,
    val tryAgain: () -> Unit,
    val changeSettings: () -> Unit,
    val backToEdit: () -> Unit,
    val confirmDiscard: () -> Unit,
    val keepEdit: () -> Unit,
    val setResultAspect: (AspectChoice) -> Unit,
    val setResultMusic: (MusicChoice) -> Unit,
    val togglePlay: () -> Unit,
    val seekTo: (Long) -> Unit,
    val edit: (fallbackName: String) -> Unit,
    val export: (fallbackName: String) -> Unit,
    val openAiProviders: () -> Unit,
)

/** The AI Auto Edit screen (design §4): its state, its one-off effects and its messages. */
@Composable
internal fun AiEditScreen(
    viewModel: AiEditViewModel,
    onBack: () -> Unit,
    onOpenEditor: (projectId: String) -> Unit,
    onOpenExport: (projectId: String) -> Unit,
    onPickMusic: () -> Unit,
    onOpenAiProviders: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val player by viewModel.player.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val musicUnusable = stringResource(R.string.auto_edit_music_unusable)
    val saveFailed = stringResource(R.string.auto_edit_save_failed)
    val stoppedSent = stringResource(R.string.auto_edit_stopped_sent)
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is AiEditEffect.OpenEditor -> onOpenEditor(effect.projectId)
                is AiEditEffect.OpenExport -> onOpenExport(effect.projectId)
                AiEditEffect.PickMusic -> onPickMusic()
                AiEditEffect.Leave -> onBack()
                // Shown aside, so a message never holds up what comes after it.
                is AiEditEffect.ShowMessage -> scope.launch {
                    snackbar.showSnackbar(
                        when (effect.message) {
                            AiEditMessage.MUSIC_FAILED -> musicUnusable
                            AiEditMessage.SAVE_FAILED -> saveFailed
                            AiEditMessage.STOPPED_AFTER_SENDING -> stoppedSent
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
    // The work runs in this screen's view model, so the screen stays awake while it runs.
    val busy = state.stage is AiEditStage.Looking || state.stage is AiEditStage.Working
    KeepScreenOnWhile(state.playing || busy, LocalView.current)
    val actions = remember(viewModel, onBack, onOpenAiProviders) {
        AiEditActions(
            back = viewModel::back,
            confirmLeave = viewModel::confirmLeave,
            stay = viewModel::stay,
            setDescription = viewModel::setDescription,
            setEngine = viewModel::setEngine,
            setStyle = viewModel::setStyle,
            setAspect = viewModel::setAspect,
            setLength = viewModel::setLength,
            setMusic = viewModel::setMusic,
            pickFromPhone = viewModel::pickFromPhone,
            make = viewModel::make,
            allow = viewModel::allow,
            refuse = viewModel::refuse,
            cancel = viewModel::cancel,
            tryAgain = viewModel::tryAgain,
            changeSettings = viewModel::changeSettings,
            backToEdit = viewModel::backToEdit,
            confirmDiscard = viewModel::confirmDiscard,
            keepEdit = viewModel::keepEdit,
            setResultAspect = viewModel::setResultAspect,
            setResultMusic = viewModel::setResultMusic,
            togglePlay = viewModel::togglePlay,
            seekTo = viewModel::seekTo,
            edit = viewModel::edit,
            export = viewModel::export,
            openAiProviders = onOpenAiProviders,
        )
    }
    Box(Modifier.fillMaxSize()) {
        AiEditContent(state = state, player = player, actions = actions)
        FfSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 80.dp))
    }
}

/**
 * The screen for [state]; [player] shows the result's preview, null while there is nothing to
 * play. [clock] tells the time the AI has been editing.
 */
@Composable
internal fun AiEditContent(state: AiEditUiState, player: Player?, actions: AiEditActions, clock: Clock = Clock.System) {
    // Leaving while the AI works asks first (design §4.4), and so does leaving an edit not yet saved.
    val asksFirst = state.stage is AiEditStage.Working || state.stage == AiEditStage.Result || state.keptEdit
    BackHandler(enabled = asksFirst, onBack = actions.back)
    Column(
        Modifier
            .fillMaxSize()
            .background(FrameflowTheme.colors.canvas),
    ) {
        FfTopBar(title = stringResource(R.string.auto_edit_title), onBack = actions.back)
        when (val stage = state.stage) {
            is AiEditStage.Looking -> LookingProgress(
                done = stage.done,
                total = stage.total,
                onCancel = actions.back,
                title = stringResource(R.string.auto_edit_getting_ready, stage.done, stage.total),
                note = stringResource(R.string.auto_edit_getting_ready_note),
            )
            AiEditStage.NothingReadable -> FfEmptyState(
                icon = FfIcons.Warning,
                title = stringResource(R.string.auto_edit_nothing_readable),
                message = stringResource(R.string.auto_edit_nothing_readable_message),
                actionLabel = stringResource(R.string.auto_edit_back),
                onAction = actions.back,
                modifier = Modifier.fillMaxSize(),
            )
            AiEditStage.Setup -> if (state.needsAi) {
                NeedsAiContent(onConnectGemini = actions.openAiProviders, onClose = actions.back, modifier = Modifier.fillMaxSize())
            } else {
                AiEditSetup(state, actions)
            }
            is AiEditStage.Working -> AiEditWorking(stage, clock, onCancel = actions.cancel)
            AiEditStage.Result -> AiEditResult(state, player, actions)
            is AiEditStage.Failed -> AiEditFailed(
                message = failureText(stage.failure),
                canTryAgain = !stage.failure.nanoMissing,
                engineReady = state.engine != null,
                fixedInSettings = stage.failure.fixedInSettings,
                keptEdit = state.keptEdit,
                actions = actions,
            )
            AiEditStage.Interrupted -> AiEditFailed(
                message = stringResource(R.string.auto_edit_interrupted),
                canTryAgain = true,
                engineReady = state.engine != null,
                fixedInSettings = false,
                keptEdit = state.keptEdit,
                actions = actions,
            )
        }
    }
    if (state.asking) {
        ConsentDialog(provider = AiProviderId.GEMINI, use = CloudUse.AUTO_EDIT, onAllow = actions.allow, onCancel = actions.refuse)
    }
    if (state.confirmingLeave) {
        val sent = (state.stage as? AiEditStage.Working)?.sent == true
        FfConfirmDialog(
            title = stringResource(R.string.auto_edit_stop_title),
            confirmLabel = stringResource(R.string.auto_edit_stop),
            dismissLabel = stringResource(R.string.auto_edit_keep_going),
            onConfirm = actions.confirmLeave,
            onDismiss = actions.stay,
            message = if (sent) stringResource(R.string.auto_edit_already_sent) else null,
            destructive = true,
        )
    }
    if (state.confirmingDiscard) {
        FfConfirmDialog(
            title = stringResource(R.string.auto_edit_discard_title),
            confirmLabel = stringResource(R.string.auto_edit_discard),
            dismissLabel = stringResource(R.string.auto_edit_cancel),
            onConfirm = actions.confirmDiscard,
            onDismiss = actions.keepEdit,
            message = stringResource(R.string.auto_edit_discard_message),
            destructive = true,
        )
    }
}
