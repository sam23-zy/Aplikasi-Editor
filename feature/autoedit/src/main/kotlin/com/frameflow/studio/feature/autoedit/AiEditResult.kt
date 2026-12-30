package com.frameflow.studio.feature.autoedit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.media3.common.Player
import com.frameflow.studio.core.autoedit.ai.EditEngine
import com.frameflow.studio.core.autoedit.ai.cleanDescription
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.TimeFormat
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.ui.report.ReportButton
import com.frameflow.studio.core.ui.report.ReportFeature
import com.frameflow.studio.core.ui.report.ReportSubject
import java.time.LocalDate

/**
 * The edit the AI made (design §4.5): its preview, what it is and what the AI chose, the notes
 * that apply, its aspect and music, Edit and Export, Try again, Change settings and Report.
 */
@Composable
internal fun AiEditResult(state: AiEditUiState, player: Player?, actions: AiEditActions) {
    var sheet by rememberSaveable { mutableStateOf<ResultSheet?>(null) }
    val result = state.result
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // The preview keeps its place above the rest, so a new aspect or music is seen as it plays.
        val previewHeight = maxHeight * PREVIEW_SHARE
        Column(Modifier.fillMaxSize()) {
            EditPreview(
                frame = state.resultAspect?.ratio ?: AspectRatio.Portrait9x16,
                player = player,
                isPlaying = state.playing,
                waiting = state.musicStatus == MusicStatus.PREPARING || state.musicStatus == MusicStatus.FINDING_BEAT,
                onTogglePlay = actions.togglePlay,
                modifier = Modifier.fillMaxWidth().height(previewHeight),
            )
            Spacer(Modifier.height(FrameflowTheme.spacing.sm))
            PlaybackBar(state.positionUs, state.durationUs, actions.seekTo)
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
            ) {
                result?.let { ResultLines(it) }
                OptionRow(
                    title = stringResource(R.string.auto_edit_aspect),
                    value = state.resultAspect?.let { aspectLabel(it) }.orEmpty(),
                    tag = "auto_edit_result_aspect",
                    onClick = { sheet = ResultSheet.ASPECT },
                )
                OptionRow(
                    title = stringResource(R.string.auto_edit_music),
                    value = state.resultMusic?.let { musicLabel(it) }.orEmpty(),
                    tag = "auto_edit_result_music",
                    note = musicNote(state.musicStatus),
                    onClick = { sheet = ResultSheet.MUSIC },
                )
            }
            ResultButtons(state, actions)
        }
    }
    ResultSheets(sheet, state, actions, onDismiss = { sheet = null })
}

/** "0:28 · 9 moments from 4 clips · Gemini", the AI's own summary, what it chose, and the notes. */
@Composable
private fun ResultLines(result: ResultSummary) {
    val colors = FrameflowTheme.colors
    val resources = LocalResources.current
    val chosen = listOfNotNull(
        stringResource(R.string.auto_edit_result_style, stringResource(result.style.label)),
        result.look?.let { lookLabel(it) }?.let { stringResource(R.string.auto_edit_result_look, stringResource(it)) },
        result.musicTitle?.let { stringResource(R.string.auto_edit_result_music, it) },
    ).reduce { line, part -> resources.getString(R.string.auto_edit_summary, line, part) }
    val notes = listOfNotNull(
        result.unusedClips.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.auto_edit_unused_clips, it, it) },
        result.askedUs?.let { stringResource(R.string.auto_edit_made_shorter, TimeFormat.duration(result.durationUs), TimeFormat.duration(it)) },
        if (result.withoutSound) stringResource(R.string.auto_edit_without_sound) else null,
        if (result.musicFailed) stringResource(R.string.auto_edit_music_failed) else null,
    )
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = FrameflowTheme.spacing.screen, vertical = FrameflowTheme.spacing.sm),
        verticalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.xs),
    ) {
        Text(
            text = stringResource(
                R.string.auto_edit_result_line,
                TimeFormat.duration(result.durationUs),
                pluralStringResource(R.plurals.auto_edit_moments, result.moments, result.moments),
                pluralStringResource(R.plurals.auto_edit_from_clips, result.clipsUsed, result.clipsUsed),
                madeByLabel(result.engine),
            ),
            style = FrameflowTheme.typography.bodyStrong,
            color = colors.textPrimary,
        )
        if (result.summary.isNotBlank()) {
            Text(stringResource(R.string.auto_edit_quoted, result.summary), style = FrameflowTheme.typography.body, color = colors.textPrimary)
        }
        Text(chosen, style = FrameflowTheme.typography.bodySmall, color = colors.textSecondary)
        notes.forEach { note -> Text(note, style = FrameflowTheme.typography.bodySmall, color = colors.textTertiary) }
    }
}

/** Edit and Export; then Try again, Change settings and Report. All but Report wait while it saves. */
@Composable
private fun ResultButtons(state: AiEditUiState, actions: AiEditActions) {
    val result = state.result
    val style = state.result?.style?.let { stringResource(it.label) }.orEmpty()
    val template = stringResource(R.string.auto_edit_fallback_name)
    val locale = LocalConfiguration.current.locales[0]
    val name = { fallbackName(template, style, LocalDate.now(), locale) }
    Column(Modifier.navigationBarsPadding()) {
        SaveButtons(
            saving = state.saving,
            onEdit = { actions.edit(name()) },
            onExport = { actions.export(name()) },
            ready = result != null,
        )
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = FrameflowTheme.spacing.sm, end = FrameflowTheme.spacing.sm, bottom = FrameflowTheme.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FfButton(
                text = stringResource(R.string.auto_edit_try_again),
                onClick = actions.tryAgain,
                style = FfButtonStyle.Ghost,
                compact = true,
                enabled = !state.saving && state.engine != null,
                modifier = Modifier.testTag("auto_edit_try_again"),
            )
            FfButton(
                text = stringResource(R.string.auto_edit_change_settings),
                onClick = actions.changeSettings,
                style = FfButtonStyle.Ghost,
                compact = true,
                enabled = !state.saving,
                modifier = Modifier.testTag("auto_edit_change_settings"),
            )
            Spacer(Modifier.weight(1f))
            // The title, texts and summary are written by AI, so the edit can be reported.
            result?.let { ReportButton(reportSubject(state, it), Modifier.testTag("auto_edit_report")) }
        }
    }
}

/** What a report of the edit names: Auto Edit, the AI and its model, and the person's description. */
internal fun reportSubject(state: AiEditUiState, result: ResultSummary): ReportSubject {
    val gemini = result.engine.engine == EditEngine.GEMINI
    return ReportSubject(
        feature = ReportFeature.AUTO_EDIT,
        provider = if (gemini) AiProviderId.GEMINI.displayName else NANO_NAME,
        model = if (gemini) result.engine.model ?: GEMINI_NAME else NANO_NAME,
        prompt = cleanDescription(state.choices.description).ifEmpty { null },
    )
}

/** How much of the screen's height the preview may take. */
private const val PREVIEW_SHARE = 0.4f

/** Names a report gives in English, whatever the app's language. */
private const val NANO_NAME = "Gemini Nano"
private const val GEMINI_NAME = "Gemini"
