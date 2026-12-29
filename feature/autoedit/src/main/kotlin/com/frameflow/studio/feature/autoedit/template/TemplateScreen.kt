package com.frameflow.studio.feature.autoedit.template

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfEmptyState
import com.frameflow.studio.core.designsystem.component.FfSnackbarHost
import com.frameflow.studio.core.designsystem.component.FfSpinner
import com.frameflow.studio.core.designsystem.component.FfTopBar
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.feature.autoedit.EditPreview
import com.frameflow.studio.feature.autoedit.KeepScreenOnWhile
import com.frameflow.studio.feature.autoedit.PlaybackBar
import com.frameflow.studio.feature.autoedit.R
import kotlinx.coroutines.launch

@Composable
internal fun TemplateScreen(viewModel: TemplateViewModel, onBack: () -> Unit, onUseTemplate: (templateId: String, slots: Int) -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val player by viewModel.player.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val musicFailed = stringResource(R.string.auto_edit_music_failed)
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is TemplateEffect.UseTemplate -> onUseTemplate(effect.templateId, effect.slots)
                // Shown aside, so a message never holds up what comes after it.
                TemplateEffect.MusicFailed -> scope.launch { snackbar.showSnackbar(musicFailed) }
            }
        }
    }
    LifecycleStartEffect(viewModel) {
        viewModel.onStart()
        onStopOrDispose { viewModel.onStop() }
    }
    KeepScreenOnWhile(state.isPlaying, LocalView.current)
    Box(Modifier.fillMaxSize()) {
        TemplateContent(
            state = state,
            player = player,
            onBack = onBack,
            onTogglePlay = viewModel::togglePlay,
            onSeek = viewModel::seekTo,
            onUseTemplate = viewModel::useTemplate,
        )
        FfSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 80.dp))
    }
}

/**
 * The template's name over its preview, a bar to move through it, "15 s · 8 clips · Neon Rush",
 * and Use template. A template that is gone says so and offers Back.
 */
@Composable
internal fun TemplateContent(
    state: TemplateUiState,
    player: Player?,
    onBack: () -> Unit,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onUseTemplate: () -> Unit,
) {
    val spacing = FrameflowTheme.spacing
    Column(
        Modifier
            .fillMaxSize()
            .background(FrameflowTheme.colors.canvas),
    ) {
        FfTopBar(title = state.name, onBack = onBack)
        when (state.stage) {
            TemplateStage.Loading -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { FfSpinner(size = 28.dp) }
            TemplateStage.Missing -> FfEmptyState(
                icon = FfIcons.Templates,
                title = stringResource(R.string.template_missing),
                actionLabel = stringResource(R.string.template_back),
                onAction = onBack,
                modifier = Modifier.fillMaxSize(),
            )
            TemplateStage.Ready -> {
                EditPreview(
                    frame = state.frame,
                    player = player,
                    isPlaying = state.isPlaying,
                    waiting = state.preparingMusic || state.building,
                    onTogglePlay = onTogglePlay,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
                Spacer(Modifier.height(spacing.sm))
                PlaybackBar(state.positionUs, state.lengthUs, onSeek)
                Text(
                    text = summary(state),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.screen),
                    style = FrameflowTheme.typography.bodySmall,
                    color = FrameflowTheme.colors.textSecondary,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(spacing.lg))
                FfButton(
                    text = stringResource(R.string.template_use),
                    onClick = onUseTemplate,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.screen)
                        .navigationBarsPadding()
                        .padding(bottom = spacing.md),
                )
            }
        }
    }
}

/** "15 s · 8 clips · Neon Rush": the length to the nearest second, the clips the person adds, and the music, if any. */
@Composable
private fun summary(state: TemplateUiState): String {
    val seconds = ((state.lengthUs + 500_000) / 1_000_000).coerceAtLeast(1).toInt()
    val length = stringResource(R.string.auto_edit_seconds, seconds)
    val clips = pluralStringResource(R.plurals.auto_edit_clips, state.mediaSlots, state.mediaSlots)
    val music = state.musicTitle
    return if (music == null) stringResource(R.string.auto_edit_summary, length, clips) else stringResource(R.string.template_summary, length, clips, music)
}
