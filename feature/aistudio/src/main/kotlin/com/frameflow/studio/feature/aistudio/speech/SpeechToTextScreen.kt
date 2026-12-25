package com.frameflow.studio.feature.aistudio.speech

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.frameflow.studio.core.ai.engine.AiFailure
import com.frameflow.studio.core.ai.speech.Paragraph
import com.frameflow.studio.core.ai.speech.SpeechLanguages
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.component.FfChip
import com.frameflow.studio.core.designsystem.component.FfEmptyState
import com.frameflow.studio.core.designsystem.component.FfLinearProgress
import com.frameflow.studio.core.designsystem.component.FfSnackbarHost
import com.frameflow.studio.core.designsystem.component.FfTopBar
import com.frameflow.studio.core.designsystem.icon.FfIcon
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.TimeFormat
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.EngineState
import com.frameflow.studio.core.model.ai.HearWith
import com.frameflow.studio.core.model.ai.KeyState
import com.frameflow.studio.core.ui.cloud.AddKeyLine
import com.frameflow.studio.core.ui.cloud.ConsentDialog
import com.frameflow.studio.core.ui.cloud.HearWithChips
import com.frameflow.studio.core.ui.cloud.cloudErrorText
import com.frameflow.studio.feature.aistudio.R
import kotlinx.coroutines.launch
import com.frameflow.studio.core.ui.R as CoreUiR

/** What the Speech to text screen can be asked to do. */
internal interface SpeechToTextActions {
    fun chooseFile()

    /** Null lets Groq tell the language itself. */
    fun chooseLanguage(tag: String?)

    fun chooseHearWith(choice: HearWith)

    /** Allows sending the file to Groq, and sends it. */
    fun allow()

    /** Does not allow sending: nothing is sent. */
    fun refuse()

    /** Opens Settings › AI providers, to add or check a key. */
    fun openAiProviders()

    fun cancel()

    fun retry()

    fun copy()

    fun share()

    fun saveText()

    fun saveSubtitles()
}

/**
 * Speech to text, bound to its [SpeechToTextViewModel]: Android's file picker opens once, as the
 * screen first appears; the transcript can be copied, shared, or saved where the person chooses.
 * [onOpenAiProviders] opens Settings › AI providers, for a Groq key.
 */
@Composable
internal fun SpeechToTextScreen(viewModel: SpeechToTextViewModel, onBack: () -> Unit, onOpenAiProviders: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val resources = LocalResources.current
    val clipboard = LocalClipboard.current
    val say = { text: String -> scope.launch { snackbar.showSnackbar(text) }; Unit }

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            val text = when (message) {
                SpeechToTextMessage.Saved -> resources.getString(R.string.speech_saved)
                SpeechToTextMessage.SaveFailed -> resources.getString(R.string.speech_save_failed)
                is SpeechToTextMessage.Stopped -> resources.getString(CoreUiR.string.cloud_stopped, message.provider.displayName)
            }
            snackbar.showSnackbar(text)
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.chooseFile(uri.toString())
    }
    val textSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(TEXT_MIME_TYPE)) { uri ->
        if (uri != null) viewModel.saveText(uri.toString())
    }
    val subtitleSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(SRT_MIME_TYPE)) { uri ->
        if (uri != null) viewModel.saveSubtitles(uri.toString())
    }
    val fileName = stringResource(R.string.speech_file_name)
    val openAiProviders by rememberUpdatedState(onOpenAiProviders)

    val actions = remember(viewModel, picker, textSaver, subtitleSaver, fileName) {
        object : SpeechToTextActions {
            override fun chooseFile() {
                try {
                    picker.launch(arrayOf("audio/*", "video/*"))
                } catch (_: ActivityNotFoundException) {
                    say(resources.getString(R.string.speech_no_file_app))
                }
            }

            override fun chooseLanguage(tag: String?) = viewModel.chooseLanguage(tag)

            override fun chooseHearWith(choice: HearWith) = viewModel.chooseHearWith(choice)

            override fun allow() = viewModel.allow()

            override fun refuse() = viewModel.refuse()

            override fun openAiProviders() = openAiProviders()

            override fun cancel() = viewModel.cancel()

            override fun retry() = viewModel.retry()

            override fun copy() {
                val clip = ClipData.newPlainText(resources.getString(R.string.speech_file_name), viewModel.textFile())
                scope.launch { clipboard.setClipEntry(ClipEntry(clip)) }
                // Android 13 and later say so themselves.
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) say(resources.getString(R.string.speech_copied))
            }

            override fun share() {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = TEXT_MIME_TYPE
                    putExtra(Intent.EXTRA_TEXT, viewModel.textFile())
                }
                try {
                    context.startActivity(Intent.createChooser(send, null))
                } catch (_: ActivityNotFoundException) {
                    say(resources.getString(R.string.speech_no_share_app))
                }
            }

            override fun saveText() = launchSave { textSaver.launch("$fileName.txt") }

            override fun saveSubtitles() = launchSave { subtitleSaver.launch("$fileName.srt") }

            private fun launchSave(open: () -> Unit) {
                try {
                    open()
                } catch (_: ActivityNotFoundException) {
                    say(resources.getString(R.string.speech_no_file_app))
                }
            }
        }
    }

    // The picker opens once, as the screen first appears; after a cancel, "Choose a file" stays.
    var asked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!asked) {
            asked = true
            actions.chooseFile()
        }
    }

    SpeechToTextContent(state = state, actions = actions, onBack = onBack, snackbar = snackbar)
}

/** The languages, then the file to choose, the listening, or what was heard and what can be done with it. */
@Composable
internal fun SpeechToTextContent(
    state: SpeechToTextUiState,
    actions: SpeechToTextActions,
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
            FfTopBar(title = stringResource(R.string.ai_feature_speech_to_text), onBack = onBack)
            val phase = state.phase
            val groq = state.hearWith == HearWith.GROQ
            if (phase !is SpeechToTextPhase.Listening) {
                HearWithChips(state.hearWith, actions::chooseHearWith, Modifier.padding(bottom = FrameflowTheme.spacing.sm))
                if (groq && state.groqKey != KeyState.SAVED) {
                    AddKeyLine(
                        AiProviderId.GROQ,
                        onOpenAiProviders = actions::openAiProviders,
                        modifier = Modifier.padding(bottom = FrameflowTheme.spacing.sm),
                        state = state.groqKey,
                    )
                }
                if (groq) GroqLanguages(state, actions) else if (state.languages.isNotEmpty()) Languages(state, actions)
            }
            val body = Modifier
                .weight(1f)
                .fillMaxWidth()
            when (phase) {
                SpeechToTextPhase.Choosing -> FfEmptyState(
                    icon = FfIcons.SpeechToText,
                    title = stringResource(R.string.speech_choose_title),
                    modifier = body,
                    message = stringResource(R.string.speech_choose_message),
                    actionLabel = stringResource(R.string.speech_choose_file),
                    onAction = actions::chooseFile,
                )
                is SpeechToTextPhase.Listening -> Listening(phase, onCancel = actions::cancel, modifier = body)
                is SpeechToTextPhase.Done -> Paragraphs(phase.paragraphs, modifier = body)
                SpeechToTextPhase.NoSpeech -> FfEmptyState(
                    icon = FfIcons.SpeechToText,
                    title = stringResource(R.string.speech_no_speech_title),
                    modifier = body,
                    message = stringResource(R.string.speech_no_speech_message),
                    actionLabel = stringResource(R.string.speech_choose_another),
                    onAction = actions::chooseFile,
                )
                SpeechToTextPhase.TooLong -> FfEmptyState(
                    icon = FfIcons.Timer,
                    title = stringResource(R.string.speech_too_long_title),
                    modifier = body,
                    message = stringResource(R.string.speech_too_long_message),
                    actionLabel = stringResource(R.string.speech_choose_another),
                    onAction = actions::chooseFile,
                )
                is SpeechToTextPhase.Failed -> {
                    // A file that cannot be read will not be read on a second try; anything else might be.
                    val unreadable = phase.failure == AiFailure.UNREADABLE
                    FfEmptyState(
                        icon = FfIcons.Warning,
                        title = stringResource(phase.failure.sentence),
                        modifier = body,
                        actionLabel = stringResource(if (unreadable) R.string.speech_choose_another else R.string.speech_try_again),
                        onAction = if (unreadable) actions::chooseFile else actions::retry,
                    )
                }
                is SpeechToTextPhase.CloudFailed -> {
                    val (label, action) = when (phase.error.remedy) {
                        Remedy.SETTINGS -> stringResource(CoreUiR.string.cloud_open_ai_providers) to actions::openAiProviders
                        Remedy.ANOTHER_FILE -> stringResource(R.string.speech_choose_another) to actions::chooseFile
                        Remedy.TRY_AGAIN -> stringResource(R.string.speech_try_again) to actions::retry
                    }
                    FfEmptyState(
                        icon = FfIcons.Warning,
                        title = cloudErrorText(phase.error, AiProviderId.GROQ),
                        modifier = body,
                        actionLabel = label,
                        onAction = action,
                    )
                }
            }
            if (phase is SpeechToTextPhase.Done) TranscriptActions(actions)
        }
        if (state.consent) ConsentDialog(AiProviderId.GROQ, onAllow = actions::allow, onCancel = actions::refuse)
        FfSnackbarHost(
            snackbar,
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding(),
        )
    }
}

/** The languages this phone can listen in, as chips; one whose model is not here yet says it is downloaded first. */
@Composable
private fun Languages(state: SpeechToTextUiState, actions: SpeechToTextActions) {
    val spacing = FrameflowTheme.spacing
    val shownIn = LocalConfiguration.current.locales[0]
    Column(Modifier.fillMaxWidth().padding(bottom = spacing.sm)) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = spacing.screen),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            state.languages.forEach { language ->
                FfChip(
                    text = SpeechLanguages.name(language.tag, shownIn),
                    selected = language.tag == state.selected,
                    onClick = { actions.chooseLanguage(language.tag) },
                )
            }
        }
        val selected = state.languages.firstOrNull { it.tag == state.selected }
        if (selected != null && selected.state != EngineState.READY) {
            Text(
                text = stringResource(R.string.speech_downloads_first, SpeechLanguages.name(selected.tag, shownIn)),
                modifier = Modifier.padding(start = spacing.screen, end = spacing.screen, top = spacing.sm),
                style = FrameflowTheme.typography.bodySmall,
                color = FrameflowTheme.colors.textSecondary,
            )
        }
    }
}

/** Groq's languages, as chips, after Detect language: Groq hears each of them, models or not. */
@Composable
private fun GroqLanguages(state: SpeechToTextUiState, actions: SpeechToTextActions) {
    val spacing = FrameflowTheme.spacing
    val shownIn = LocalConfiguration.current.locales[0]
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = spacing.sm)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = spacing.screen),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        FfChip(
            text = stringResource(CoreUiR.string.cloud_detect_language),
            selected = state.selected == null,
            onClick = { actions.chooseLanguage(null) },
        )
        state.groqLanguages.forEach { tag ->
            FfChip(
                text = SpeechLanguages.name(tag, shownIn),
                selected = tag == state.selected,
                onClick = { actions.chooseLanguage(tag) },
            )
        }
    }
}

@Composable
private fun Listening(phase: SpeechToTextPhase.Listening, onCancel: () -> Unit, modifier: Modifier) {
    val spacing = FrameflowTheme.spacing
    val percent = (phase.progress * PERCENT).toInt()
    val provider = phase.provider
    Column(
        modifier = modifier.padding(horizontal = spacing.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = when {
                provider != null -> stringResource(R.string.speech_listening_with, provider.displayName, percent)
                phase.downloading -> stringResource(R.string.speech_downloading_model, percent)
                else -> stringResource(R.string.speech_listening, percent)
            },
            style = FrameflowTheme.typography.body,
            color = FrameflowTheme.colors.textPrimary,
        )
        Spacer(Modifier.height(spacing.md))
        FfLinearProgress(progress = phase.progress, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(spacing.lg))
        FfButton(text = stringResource(R.string.speech_cancel), onClick = onCancel, style = FfButtonStyle.Ghost, compact = true)
        if (provider != null) {
            Spacer(Modifier.height(spacing.sm))
            Text(
                text = stringResource(CoreUiR.string.cloud_cancel_note, provider.displayName),
                style = FrameflowTheme.typography.caption,
                color = FrameflowTheme.colors.textTertiary,
            )
        }
    }
}

/** What a cloud refusal asks of the person: a look at Settings › AI providers, another file, or another try. */
private enum class Remedy { SETTINGS, ANOTHER_FILE, TRY_AGAIN }

private val CloudError.remedy: Remedy
    get() = when (this) {
        CloudError.NoKey, CloudError.EnterKeyAgain, CloudError.KeyRejected, CloudError.NoCredits, is CloudError.LimitReached,
        CloudError.NeedsConsent,
        -> Remedy.SETTINGS
        CloudError.TooLarge, CloudError.Unreadable, CloudError.ContentFiltered -> Remedy.ANOTHER_FILE
        CloudError.NoInternet, CloudError.TimedOut, is CloudError.TooManyRequests, is CloudError.ProviderMessage,
        CloudError.ProviderTrouble, CloudError.UnexpectedAnswer, CloudError.NotEnoughMemory, CloudError.NoSpace,
        -> Remedy.TRY_AGAIN
    }

/** Each paragraph under its time; the words can be selected and copied a part at a time. */
@Composable
private fun Paragraphs(paragraphs: List<Paragraph>, modifier: Modifier) {
    val spacing = FrameflowTheme.spacing
    SelectionContainer(modifier) {
        LazyColumn(Modifier.fillMaxSize()) {
            items(paragraphs) { paragraph ->
                Column(Modifier.fillMaxWidth().padding(horizontal = spacing.screen, vertical = spacing.sm)) {
                    Text(
                        text = TimeFormat.duration(paragraph.startUs),
                        style = FrameflowTheme.typography.numeric,
                        color = FrameflowTheme.colors.textTertiary,
                    )
                    Spacer(Modifier.height(spacing.xxs))
                    Text(paragraph.text, style = FrameflowTheme.typography.body, color = FrameflowTheme.colors.textPrimary)
                }
            }
        }
    }
}

/** Copy and Share, then the two saves. */
@Composable
private fun TranscriptActions(actions: SpeechToTextActions) {
    val spacing = FrameflowTheme.spacing
    Column(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = spacing.screen, vertical = spacing.md),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
            ActionButton(R.string.speech_copy, FfIcons.Duplicate, actions::copy, Modifier.weight(1f))
            ActionButton(R.string.speech_share, FfIcons.Share, actions::share, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
            ActionButton(R.string.speech_save_text, FfIcons.Draft, actions::saveText, Modifier.weight(1f))
            ActionButton(R.string.speech_save_subtitles, FfIcons.Subtitles, actions::saveSubtitles, Modifier.weight(1f))
        }
    }
}

@Composable
private fun ActionButton(@StringRes text: Int, icon: FfIcon, onClick: () -> Unit, modifier: Modifier) {
    FfButton(text = stringResource(text), onClick = onClick, modifier = modifier, style = FfButtonStyle.Secondary, icon = icon, compact = true)
}

/** What each failure says, here: the file is a sound or a video, not a picture. */
private val AiFailure.sentence: Int
    @StringRes get() = when (this) {
        AiFailure.ENGINE_UNAVAILABLE -> R.string.speech_failed_unavailable
        AiFailure.DOWNLOAD_FAILED -> R.string.speech_failed_download
        AiFailure.UNREADABLE -> R.string.speech_failed_unreadable
        AiFailure.NO_SPACE -> R.string.speech_failed_no_space
        AiFailure.ENGINE_FAILED -> R.string.speech_failed_engine
    }

private const val TEXT_MIME_TYPE = "text/plain"
private const val SRT_MIME_TYPE = "application/x-subrip"
private const val PERCENT = 100
