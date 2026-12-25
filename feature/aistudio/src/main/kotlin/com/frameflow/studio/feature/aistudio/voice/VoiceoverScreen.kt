package com.frameflow.studio.feature.aistudio.voice

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.frameflow.studio.core.ai.engine.OfflineVoice
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.component.FfEmptyState
import com.frameflow.studio.core.designsystem.component.FfSnackbarHost
import com.frameflow.studio.core.designsystem.component.FfSpinner
import com.frameflow.studio.core.designsystem.component.FfTopBar
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.ui.voice.VoicePicker
import com.frameflow.studio.core.ui.voice.VoiceRates
import com.frameflow.studio.core.ui.voice.VoiceTextField
import com.frameflow.studio.core.ui.voice.openVoiceSettings
import com.frameflow.studio.core.ui.voice.rememberVoiceDraft
import com.frameflow.studio.feature.aistudio.R
import kotlinx.coroutines.launch

/** What the Voiceover screen asks for. */
internal interface VoiceoverActions {
    fun preview(text: String, voiceId: String, speed: Float, pitch: Float)

    fun stop()

    fun saveToMusic(text: String, voiceId: String, speed: Float, pitch: Float)

    fun openVoiceSettings()
}

/** Voiceover: words spoken by one of the phone's voices, heard, then saved into Music/FRAMEFLOW. */
@Composable
fun VoiceoverScreen(viewModel: VoiceoverViewModel, onBack: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            val text = when (message) {
                VoiceoverMessage.SavedToMusic -> R.string.voiceover_saved
                VoiceoverMessage.SaveFailed -> R.string.voiceover_save_failed
            }
            snackbar.showSnackbar(resources.getString(text))
        }
    }

    // Back from Android's voice settings, the voices are looked for again; leaving the screen stops a preview.
    val resumes = remember { IntArray(1) }
    LifecycleResumeEffect(viewModel) {
        if (resumes[0]++ > 0) viewModel.loadVoices()
        onPauseOrDispose { viewModel.stopVoiceover() }
    }

    val save = rememberMusicSave(
        onSave = viewModel::saveToMusic,
        onRefused = { scope.launch { snackbar.showSnackbar(resources.getString(R.string.voiceover_storage_needed)) } },
    )
    val actions = remember(viewModel, save) {
        object : VoiceoverActions {
            override fun preview(text: String, voiceId: String, speed: Float, pitch: Float) = viewModel.previewVoiceover(text, voiceId, speed, pitch)

            override fun stop() = viewModel.stopVoiceover()

            override fun saveToMusic(text: String, voiceId: String, speed: Float, pitch: Float) = save(MusicSave(text, voiceId, speed, pitch))

            override fun openVoiceSettings() {
                if (!openVoiceSettings(context)) scope.launch { snackbar.showSnackbar(resources.getString(R.string.voiceover_no_settings_app)) }
            }
        }
    }
    VoiceoverContent(state, actions, onBack = onBack, snackbar = snackbar)
}

/** The words, voice, speed and pitch of one save to Music, held while Android asks for storage. */
private data class MusicSave(val text: String, val voiceId: String, val speed: Float, val pitch: Float)

/** Saves to Music, after Android 8 and 9 have given the app their shared storage. */
@Composable
private fun rememberMusicSave(onSave: (String, String, Float, Float) -> Unit, onRefused: () -> Unit): (MusicSave) -> Unit {
    val context = LocalContext.current
    val saveNow by rememberUpdatedState(onSave)
    val refused by rememberUpdatedState(onRefused)
    val waiting = remember { arrayOfNulls<MusicSave>(1) }
    val storage = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val save = waiting[0]
        waiting[0] = null
        when {
            !granted -> refused()
            save != null -> saveNow(save.text, save.voiceId, save.speed, save.pitch)
        }
    }
    return remember(storage) {
        { save ->
            val asks = Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
                context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
            if (asks) {
                waiting[0] = save
                storage.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            } else {
                saveNow(save.text, save.voiceId, save.speed, save.pitch)
            }
        }
    }
}

/**
 * The words, the phone's voices, Speed and Pitch, then Preview and Save to Music; with no voice on
 * the phone, the way to Android's voice settings instead.
 */
@Composable
internal fun VoiceoverContent(
    state: VoiceoverUiState,
    actions: VoiceoverActions,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
) {
    Box(
        modifier
            .fillMaxSize()
            .background(FrameflowTheme.colors.canvas),
    ) {
        Column(Modifier.fillMaxSize()) {
            FfTopBar(title = stringResource(R.string.voiceover_title), onBack = onBack)
            val body = Modifier
                .weight(1f)
                .fillMaxWidth()
            val voices = state.voices
            when {
                voices == null -> Box(body, contentAlignment = Alignment.Center) { FfSpinner() }
                voices.voices.isEmpty() -> FfEmptyState(
                    icon = FfIcons.Voiceover,
                    title = stringResource(R.string.voiceover_no_voice_title),
                    modifier = body,
                    message = stringResource(R.string.voiceover_no_voice_message),
                    actionLabel = stringResource(R.string.voiceover_voice_settings),
                    onAction = actions::openVoiceSettings,
                )
                else -> Controls(state, voices.voices, actions, body)
            }
        }
        FfSnackbarHost(
            snackbar,
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding(),
        )
    }
}

@Composable
private fun Controls(state: VoiceoverUiState, voices: List<OfflineVoice>, actions: VoiceoverActions, modifier: Modifier) {
    val spacing = FrameflowTheme.spacing
    val colors = FrameflowTheme.colors
    val draft = rememberVoiceDraft(voices, state.voiceId)
    Column(
        modifier = modifier
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.screen, vertical = spacing.lg),
        verticalArrangement = Arrangement.spacedBy(spacing.lg),
    ) {
        VoiceTextField(draft, minLines = 4, maxLines = 8)
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            Text(stringResource(R.string.voiceover_voice), style = FrameflowTheme.typography.sectionLabel, color = colors.textSecondary)
            VoicePicker(voices, selected = draft.voiceId, onSelect = { draft.voiceId = it })
        }
        VoiceRates(draft)
        val voiceId = draft.voiceId
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
            if (state.speaking) {
                FfButton(
                    text = stringResource(R.string.voiceover_stop),
                    onClick = actions::stop,
                    modifier = Modifier.weight(1f),
                    style = FfButtonStyle.Secondary,
                    icon = FfIcons.Stop,
                )
            } else {
                FfButton(
                    text = stringResource(R.string.voiceover_preview),
                    onClick = { if (voiceId != null) actions.preview(draft.words, voiceId, draft.speed, draft.pitch) },
                    modifier = Modifier.weight(1f),
                    style = FfButtonStyle.Secondary,
                    icon = FfIcons.Play,
                    enabled = draft.canSpeak && !state.saving,
                )
            }
            FfButton(
                text = stringResource(if (state.saving) R.string.voiceover_saving else R.string.voiceover_save_to_music),
                onClick = { if (voiceId != null) actions.saveToMusic(draft.words, voiceId, draft.speed, draft.pitch) },
                modifier = Modifier.weight(1f),
                icon = FfIcons.Music,
                enabled = draft.canSpeak && !state.saving,
            )
        }
        Text(
            text = stringResource(R.string.voiceover_where),
            style = FrameflowTheme.typography.caption,
            color = colors.textTertiary,
        )
    }
}
