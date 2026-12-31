package com.frameflow.studio.feature.autoedit

import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.ai.autoedit.RunStage
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.component.FfLinearProgress
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.TimeFormat
import com.frameflow.studio.core.ui.R as CoreUiR
import kotlinx.coroutines.delay

/**
 * What the AI is doing, with only real progress (design §4.4): counts where the step has them,
 * the time so far while the AI edits, Cancel, and a word that Google counts a request once sent.
 */
@Composable
internal fun AiEditWorking(stage: AiEditStage.Working, clock: Clock, onCancel: () -> Unit) {
    val colors = FrameflowTheme.colors
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = FrameflowTheme.spacing.screen),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stepText(stage.step),
            style = FrameflowTheme.typography.bodyStrong,
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
        )
        val thinking = (stage.step as? WorkStep.Run)?.stage as? RunStage.Thinking
        if (thinking != null) {
            Spacer(Modifier.height(FrameflowTheme.spacing.xs))
            val now = rememberNowMillis(clock)
            Text(
                text = TimeFormat.duration((now - thinking.sinceMillis).coerceAtLeast(0) * MICROS_PER_MILLI),
                style = FrameflowTheme.typography.timecode,
                color = colors.textSecondary,
            )
        }
        Spacer(Modifier.height(FrameflowTheme.spacing.md))
        FfLinearProgress(progress = stepProgress(stage.step), modifier = Modifier.testTag("auto_edit_progress"))
        if (stage.sent) {
            Spacer(Modifier.height(FrameflowTheme.spacing.md))
            Text(
                text = stringResource(R.string.auto_edit_already_sent),
                style = FrameflowTheme.typography.bodySmall,
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(FrameflowTheme.spacing.xl))
        FfButton(
            text = stringResource(R.string.auto_edit_cancel),
            onClick = onCancel,
            style = FfButtonStyle.Outline,
            modifier = Modifier.testTag("auto_edit_cancel"),
        )
    }
}

/**
 * Why no edit was made (design §4.6), with Try again where another go can help, held while no AI
 * can make it ([engineReady]); Change settings; and AI providers when the fix is there.
 */
@Composable
internal fun AiEditFailed(
    message: String,
    canTryAgain: Boolean,
    engineReady: Boolean,
    fixedInSettings: Boolean,
    keptEdit: Boolean,
    actions: AiEditActions,
) {
    val colors = FrameflowTheme.colors
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = FrameflowTheme.spacing.xxl),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        FfIconImage(FfIcons.Warning, contentDescription = null, modifier = Modifier.size(36.dp), tint = colors.textTertiary)
        Spacer(Modifier.height(FrameflowTheme.spacing.lg))
        Text(message, style = FrameflowTheme.typography.bodyStrong, color = colors.textPrimary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(FrameflowTheme.spacing.xl))
        if (fixedInSettings) {
            FfButton(text = stringResource(CoreUiR.string.cloud_open_ai_providers), onClick = actions.openAiProviders)
            Spacer(Modifier.height(FrameflowTheme.spacing.md))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.md)) {
            if (canTryAgain) {
                FfButton(
                    text = stringResource(R.string.auto_edit_try_again),
                    onClick = actions.tryAgain,
                    style = if (fixedInSettings) FfButtonStyle.Outline else FfButtonStyle.Secondary,
                    enabled = engineReady,
                    modifier = Modifier.testTag("auto_edit_try_again"),
                )
            }
            FfButton(
                text = stringResource(R.string.auto_edit_change_settings),
                onClick = actions.changeSettings,
                style = FfButtonStyle.Outline,
                modifier = Modifier.testTag("auto_edit_change_settings"),
            )
        }
        // The result Try again set aside, still there to go back to.
        if (keptEdit) {
            Spacer(Modifier.height(FrameflowTheme.spacing.md))
            FfButton(
                text = stringResource(R.string.auto_edit_back_to_edit),
                onClick = actions.backToEdit,
                style = FfButtonStyle.Outline,
                modifier = Modifier.testTag("auto_edit_back_to_edit"),
            )
        }
    }
}

/**
 * The time now by [clock], moved on each second while shown. It waits for a frame as an endless
 * animation does, so a test, which stops those, is not kept busy by it.
 */
@Composable
private fun rememberNowMillis(clock: Clock): Long {
    var now by remember(clock) { mutableLongStateOf(clock.nowMillis()) }
    LaunchedEffect(clock) {
        while (true) {
            now = clock.nowMillis()
            delay(MILLIS_PER_SECOND)
            withInfiniteAnimationFrameMillis { }
        }
    }
    return now
}

private const val MILLIS_PER_SECOND = 1_000L
private const val MICROS_PER_MILLI = 1_000L
