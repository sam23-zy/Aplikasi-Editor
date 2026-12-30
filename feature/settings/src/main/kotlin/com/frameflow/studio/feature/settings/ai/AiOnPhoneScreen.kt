package com.frameflow.studio.feature.settings.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.frameflow.studio.core.ai.engine.UnavailableReason
import com.frameflow.studio.core.ai.speech.SpeechLanguages
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.component.FfListRow
import com.frameflow.studio.core.designsystem.component.FfSectionHeader
import com.frameflow.studio.core.designsystem.component.FfSnackbarHost
import com.frameflow.studio.core.designsystem.component.FfSpinner
import com.frameflow.studio.core.designsystem.component.FfTopBar
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ai.AiEngine
import com.frameflow.studio.core.model.ai.EngineState
import com.frameflow.studio.core.ui.voice.openVoiceSettings
import com.frameflow.studio.feature.settings.R
import kotlinx.coroutines.launch

/** What the AI on this phone page can ask for. */
internal interface AiOnPhoneActions {
    fun download(engine: AiEngine)

    fun downloadLanguage(tag: String)

    fun openVoiceSettings()
}

/** AI on this phone: each engine as the phone has it, with downloads and Android's voice settings. */
@Composable
internal fun AiOnPhoneScreen(viewModel: AiOnPhoneViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.messages.collect { message ->
                when (message) {
                    AiOnPhoneMessage.DownloadFailed -> snackbar.showSnackbar(resources.getString(R.string.ai_on_phone_download_failed))
                }
            }
        }
    }
    // Back from Android's voice settings, or from a tool that downloaded a model, every engine is asked again.
    val resumes = remember { IntArray(1) }
    LifecycleResumeEffect(viewModel) {
        if (resumes[0]++ > 0) viewModel.refresh()
        onPauseOrDispose {}
    }
    val actions = remember(viewModel) {
        object : AiOnPhoneActions {
            override fun download(engine: AiEngine) = viewModel.download(engine)

            override fun downloadLanguage(tag: String) = viewModel.downloadLanguage(tag)

            override fun openVoiceSettings() {
                if (!openVoiceSettings(context)) {
                    scope.launch { snackbar.showSnackbar(resources.getString(R.string.ai_on_phone_no_settings_app)) }
                }
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        AiOnPhoneContent(state, actions, onBack)
        FfSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars))
    }
}

@Composable
internal fun AiOnPhoneContent(
    state: AiOnPhoneUiState,
    actions: AiOnPhoneActions,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = FrameflowTheme.spacing
    val shownIn = LocalConfiguration.current.locales[0]
    Column(
        modifier
            .fillMaxSize()
            .background(FrameflowTheme.colors.canvas)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
    ) {
        FfTopBar(title = stringResource(R.string.ai_on_phone_title), onBack = onBack)
        if (!state.loaded) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { FfSpinner(size = 28.dp) }
            return@Column
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = spacing.xxl),
        ) {
            item(key = "note") {
                Text(
                    text = stringResource(R.string.ai_on_phone_note),
                    modifier = Modifier.padding(horizontal = spacing.screen, vertical = spacing.sm),
                    style = FrameflowTheme.typography.body,
                    color = FrameflowTheme.colors.textSecondary,
                )
            }
            item(key = "pictures") {
                FfSectionHeader(stringResource(R.string.ai_on_phone_section_pictures))
                ModelRow(stringResource(R.string.ai_on_phone_subjects), state.subjects, onDownload = { actions.download(AiEngine.SUBJECTS) })
                ModelRow(stringResource(R.string.ai_on_phone_faces), state.faces, onDownload = { actions.download(AiEngine.FACES) })
                ModelRow(stringResource(R.string.ai_on_phone_nano), state.nano, onDownload = { actions.download(AiEngine.GEMINI_NANO) })
            }
            item(key = "speech_header") { FfSectionHeader(stringResource(R.string.ai_on_phone_section_speech)) }
            val speechUnavailable = state.speechUnavailable
            if (speechUnavailable != null) {
                item(key = "speech_unavailable") {
                    FfListRow(
                        title = stringResource(R.string.ai_on_phone_speech_tools),
                        modifier = OneItem,
                        subtitle = stringResource(R.string.ai_on_phone_not_available, reasonText(speechUnavailable)),
                    )
                }
            } else {
                items(state.speech, key = { "language_${it.tag}" }) { language ->
                    FfListRow(
                        title = SpeechLanguages.name(language.tag, shownIn),
                        modifier = OneItem,
                        subtitle = stateText(language.state, language.progress, UnavailableReason.NOT_SUPPORTED, waiting = language.waiting),
                        trailing = if (language.state == EngineState.DOWNLOADABLE && !language.waiting) {
                            {
                                FfButton(
                                    text = stringResource(R.string.ai_on_phone_download),
                                    onClick = { actions.downloadLanguage(language.tag) },
                                    style = FfButtonStyle.Secondary,
                                    compact = true,
                                )
                            }
                        } else {
                            null
                        },
                    )
                }
            }
            item(key = "voices") {
                FfSectionHeader(stringResource(R.string.ai_on_phone_section_voices))
                val voices = state.voices
                FfListRow(
                    title = voices.engineName ?: stringResource(R.string.ai_on_phone_voices_engine),
                    modifier = OneItem,
                    subtitle = if (voices.state == EngineState.READY) {
                        pluralStringResource(R.plurals.ai_on_phone_offline_voices, voices.count, voices.count)
                    } else {
                        stringResource(R.string.ai_on_phone_not_available, reasonText(voices.reason ?: UnavailableReason.NO_OFFLINE_VOICE))
                    },
                    trailing = {
                        FfButton(
                            text = stringResource(R.string.ai_on_phone_voice_settings),
                            onClick = actions::openVoiceSettings,
                            style = FfButtonStyle.Secondary,
                            compact = true,
                        )
                    },
                )
            }
        }
    }
}

/** A row's name and state, read as one item; its button stays a stop of its own. */
private val OneItem = Modifier.semantics(mergeDescendants = true) {}

/** A model the phone downloads: its state, and "Download now" while it is still to download. */
@Composable
private fun ModelRow(title: String, row: EngineRow, onDownload: () -> Unit) {
    FfListRow(
        title = title,
        modifier = OneItem,
        subtitle = stateText(row.state, row.progress, row.reason ?: UnavailableReason.NOT_SUPPORTED),
        trailing = if (row.state == EngineState.DOWNLOADABLE) {
            {
                FfButton(
                    text = stringResource(R.string.ai_on_phone_download_now),
                    onClick = onDownload,
                    style = FfButtonStyle.Secondary,
                    compact = true,
                )
            }
        } else {
            null
        },
    )
}

/** "Ready", "Downloads when first used", "Downloading n%", "Not available: <reason>"; [waiting] for the language before it. */
@Composable
private fun stateText(state: EngineState, progress: Float?, reason: UnavailableReason, waiting: Boolean = false): String = when {
    waiting -> stringResource(R.string.ai_on_phone_waiting)
    progress != null -> stringResource(R.string.ai_on_phone_downloading, (progress * 100).toInt())
    else -> when (state) {
        EngineState.READY -> stringResource(R.string.ai_on_phone_ready)
        EngineState.DOWNLOADABLE -> stringResource(R.string.ai_on_phone_downloads_when_used)
        EngineState.DOWNLOADING -> stringResource(R.string.ai_on_phone_downloading_elsewhere)
        EngineState.UNAVAILABLE -> stringResource(R.string.ai_on_phone_not_available, reasonText(reason))
    }
}

@Composable
private fun reasonText(reason: UnavailableReason): String = stringResource(
    when (reason) {
        UnavailableReason.PLAY_SERVICES_MISSING -> R.string.ai_on_phone_reason_play_services
        UnavailableReason.ANDROID_TOO_OLD -> R.string.ai_on_phone_reason_android
        UnavailableReason.NO_OFFLINE_VOICE -> R.string.ai_on_phone_reason_no_voice
        UnavailableReason.NOT_SUPPORTED -> R.string.ai_on_phone_reason_not_offered
    },
)
