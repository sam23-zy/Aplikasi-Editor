package com.frameflow.studio.feature.aistudio.generate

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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.frameflow.studio.core.ai.cloud.CloudJobState
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.component.FfSlider
import com.frameflow.studio.core.designsystem.component.FfSnackbarHost
import com.frameflow.studio.core.designsystem.component.FfTopBar
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudRules
import com.frameflow.studio.core.model.ai.KeyState
import com.frameflow.studio.core.ui.cloud.AddKeyLine
import com.frameflow.studio.core.ui.cloud.ConsentDialog
import com.frameflow.studio.core.ui.cloud.cloudErrorText
import com.frameflow.studio.core.ui.report.ReportButton
import com.frameflow.studio.core.ui.report.ReportSubject
import com.frameflow.studio.feature.aistudio.R
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import com.frameflow.studio.core.ui.R as CoreUiR

/** What the Music generation screen asks for. */
internal interface MusicActions {
    fun setPrompt(text: String)

    fun setSeconds(seconds: Int)

    fun make()

    fun allow()

    fun refuse()

    fun cancel()

    fun play()

    fun stop()

    fun save()

    fun discard()

    fun openAiProviders()
}

/**
 * Music generation, bound to its [MusicViewModel]: music from words, heard here and saved into
 * Music/FRAMEFLOW. [onOpenAiProviders] opens Settings › AI providers, for a Stability AI key.
 */
@Composable
internal fun MusicScreen(viewModel: MusicViewModel, onBack: () -> Unit, onOpenAiProviders: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    val openProviders by rememberUpdatedState(onOpenAiProviders)

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            val text = when (message) {
                GenerateMessage.Saved -> resources.getString(R.string.music_saved)
                GenerateMessage.SaveFailed -> resources.getString(R.string.music_save_failed)
                is GenerateMessage.Stopped -> resources.getString(CoreUiR.string.cloud_stopped, message.provider.displayName)
                is GenerateMessage.Failed -> cloudErrorText(resources, message.error, message.provider)
                // Music is not opened as a project.
                is GenerateMessage.OpenProject -> null
                // Music is not made by a model chosen from a list.
                GenerateMessage.NoModel -> null
            }
            if (text != null) snackbar.showSnackbar(text)
        }
    }

    val withStorage = rememberStorageAccess(
        onRefused = { scope.launch { snackbar.showSnackbar(resources.getString(R.string.music_storage_needed)) } },
    )
    val actions = remember(viewModel, withStorage) {
        object : MusicActions {
            override fun setPrompt(text: String) = viewModel.setPrompt(text)

            override fun setSeconds(seconds: Int) = viewModel.setSeconds(seconds)

            override fun make() = viewModel.make()

            override fun allow() = viewModel.allow()

            override fun refuse() = viewModel.refuse()

            override fun cancel() = viewModel.cancel()

            override fun play() = viewModel.play()

            override fun stop() = viewModel.stop()

            override fun save() = withStorage { viewModel.save() }

            override fun discard() = viewModel.discard()

            override fun openAiProviders() = openProviders()
        }
    }
    MusicContent(state, actions, onBack = onBack, snackbar = snackbar)
}

/**
 * The words and the length (5 seconds to 3 minutes), then Make music; while the music is made,
 * how long it has taken and Cancel; once it is made, Play, Save to Music and Discard.
 */
@Composable
internal fun MusicContent(
    state: MusicUiState,
    actions: MusicActions,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
) {
    val spacing = FrameflowTheme.spacing
    val colors = FrameflowTheme.colors
    Box(
        modifier
            .fillMaxSize()
            .background(colors.canvas),
    ) {
        Column(Modifier.fillMaxSize()) {
            FfTopBar(title = stringResource(R.string.ai_feature_music_generation), onBack = onBack)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = spacing.screen, vertical = spacing.lg),
                verticalArrangement = Arrangement.spacedBy(spacing.lg),
            ) {
                PromptField(
                    value = state.prompt,
                    onValueChange = actions::setPrompt,
                    label = stringResource(R.string.music_prompt),
                    tag = "music_prompt",
                )
                LengthSlider(state.seconds, actions::setSeconds)
                Text(
                    text = stringResource(CoreUiR.string.cloud_uses, AiProviderId.STABILITY.displayName),
                    style = FrameflowTheme.typography.caption,
                    color = colors.textSecondary,
                )
                if (state.key != KeyState.SAVED) {
                    AddKeyLine(AiProviderId.STABILITY, onOpenAiProviders = actions::openAiProviders, state = state.key, inset = false)
                }
                val job = state.job
                when {
                    job != null && job.state is CloudJobState.Running -> RunningRow(job, onCancel = actions::cancel)
                    job?.result != null -> MusicResult(job.title, state.playing, state.saving, actions, state.report)
                    else -> FfButton(
                        text = stringResource(R.string.music_make),
                        onClick = actions::make,
                        modifier = Modifier.fillMaxWidth(),
                        icon = FfIcons.MusicGeneration,
                        enabled = state.canMake,
                    )
                }
                if (state.saved) {
                    Text(
                        text = stringResource(R.string.music_saved),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        style = FrameflowTheme.typography.body,
                        color = colors.textPrimary,
                    )
                }
                Text(
                    text = stringResource(R.string.music_where),
                    style = FrameflowTheme.typography.caption,
                    color = colors.textTertiary,
                )
            }
        }
        FfSnackbarHost(
            snackbar,
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding(),
        )
    }
    if (state.consent) ConsentDialog(AiProviderId.STABILITY, onAllow = actions::allow, onCancel = actions::refuse)
}

/** How long the music runs, shown as m:ss and moved a second at a time. */
@Composable
private fun LengthSlider(seconds: Int, onSeconds: (Int) -> Unit) {
    val colors = FrameflowTheme.colors
    val label = stringResource(R.string.music_length)
    val length = elapsedText(seconds * MILLIS_PER_SECOND)
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, modifier = Modifier.weight(1f), style = FrameflowTheme.typography.sectionLabel, color = colors.textSecondary)
            Text(length, style = FrameflowTheme.typography.body, color = colors.textPrimary)
        }
        FfSlider(
            value = seconds.toFloat(),
            onValueChange = { onSeconds(it.roundToInt()) },
            contentDescription = label,
            valueText = length,
            valueRange = CloudRules.MUSIC_SECONDS.first.toFloat()..CloudRules.MUSIC_SECONDS.last.toFloat(),
        )
    }
}

/**
 * The music made, the words it was made from, Play or Stop, Save to Music and Discard, which wait
 * while a save runs, and Report.
 */
@Composable
private fun MusicResult(title: String, playing: Boolean, saving: Boolean, actions: MusicActions, report: ReportSubject?) {
    val spacing = FrameflowTheme.spacing
    val colors = FrameflowTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            FfButton(
                text = stringResource(if (playing) R.string.music_stop else R.string.music_play),
                onClick = if (playing) actions::stop else actions::play,
                style = FfButtonStyle.Secondary,
                icon = if (playing) FfIcons.Stop else FfIcons.Play,
                enabled = !saving,
                compact = true,
            )
            Text(
                text = title,
                modifier = Modifier.weight(1f),
                style = FrameflowTheme.typography.body,
                color = colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        FfButton(
            text = stringResource(if (saving) R.string.generate_saving else R.string.music_save),
            onClick = actions::save,
            modifier = Modifier.fillMaxWidth(),
            icon = FfIcons.Download,
            enabled = !saving,
        )
        FfButton(
            text = stringResource(R.string.generate_discard),
            onClick = actions::discard,
            modifier = Modifier.fillMaxWidth(),
            style = FfButtonStyle.Ghost,
            enabled = !saving,
        )
        if (report != null) ReportButton(report)
    }
}

private const val MILLIS_PER_SECOND = 1_000L
