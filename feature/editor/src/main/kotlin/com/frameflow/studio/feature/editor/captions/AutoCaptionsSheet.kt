package com.frameflow.studio.feature.editor.captions

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.ai.engine.SpeechLanguage
import com.frameflow.studio.core.ai.speech.SpeechLanguages
import com.frameflow.studio.core.designsystem.component.FfBottomSheet
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.EngineState
import com.frameflow.studio.core.model.ai.HearWith
import com.frameflow.studio.core.model.ai.KeyState
import com.frameflow.studio.core.model.ai.host
import com.frameflow.studio.core.ui.cloud.AddKeyLine
import com.frameflow.studio.core.ui.cloud.HearWithChips
import com.frameflow.studio.feature.editor.AutoCaptionsUi
import com.frameflow.studio.feature.editor.EditorActions
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.SwitchRow
import kotlin.math.roundToInt
import com.frameflow.studio.core.ui.R as CoreUiR

/**
 * The Auto captions sheet: where the sound is heard (on this phone, or by Groq with the person's
 * key), the languages captions can listen in, Replace when the project has captions, and Start.
 * On the phone each language shows its state and a Download for one not yet here; Groq hears
 * every language, or tells it itself, and without a saved key says where to add one.
 */
@Composable
internal fun AutoCaptionsSheet(sheet: AutoCaptionsUi, actions: EditorActions, modifier: Modifier = Modifier) {
    val spacing = FrameflowTheme.spacing
    val groq = sheet.hearWith == HearWith.GROQ
    FfBottomSheet(
        onDismiss = actions::closeAutoCaptions,
        modifier = modifier,
        title = stringResource(R.string.editor_auto_captions),
        subtitle = if (groq) {
            stringResource(R.string.editor_auto_captions_cloud_privacy, AiProviderId.GROQ.displayName, AiProviderId.GROQ.host)
        } else {
            stringResource(R.string.editor_auto_captions_privacy)
        },
    ) {
        SectionLabel(stringResource(CoreUiR.string.cloud_listen_with))
        HearWithChips(sheet.hearWith, actions::chooseHearWith, Modifier.padding(bottom = spacing.md))
        if (groq && sheet.groqKey != KeyState.SAVED) {
            AddKeyLine(
                AiProviderId.GROQ,
                onOpenAiProviders = actions::openAiProviders,
                modifier = Modifier.padding(bottom = spacing.sm),
                state = sheet.groqKey,
            )
        }
        SectionLabel(stringResource(R.string.editor_auto_captions_language))
        val shownIn = LocalConfiguration.current.locales[0]
        if (groq) {
            ChoiceRow(
                name = stringResource(CoreUiR.string.cloud_detect_language),
                selected = sheet.selected == null,
                enabled = true,
                onChoose = { actions.chooseCaptionLanguage(null) },
            )
        }
        sheet.languages.forEach { language ->
            if (groq) {
                ChoiceRow(
                    name = SpeechLanguages.name(language.tag, shownIn),
                    selected = language.tag == sheet.selected,
                    enabled = true,
                    onChoose = { actions.chooseCaptionLanguage(language.tag) },
                )
            } else {
                LanguageRow(
                    language = language,
                    name = SpeechLanguages.name(language.tag, shownIn),
                    selected = language.tag == sheet.selected,
                    downloading = sheet.downloading[language.tag],
                    failed = language.tag == sheet.downloadFailed,
                    onChoose = { actions.chooseCaptionLanguage(language.tag) },
                    onDownload = { actions.downloadCaptionLanguage(language.tag) },
                )
            }
        }
        if (sheet.hasCaptions) {
            Box(Modifier.padding(horizontal = spacing.screen, vertical = spacing.xs)) {
                SwitchRow(
                    text = stringResource(R.string.editor_auto_captions_replace),
                    checked = sheet.replace,
                    onCheckedChange = actions::setReplaceCaptions,
                )
            }
        }
        FfButton(
            text = stringResource(R.string.editor_auto_captions_start),
            onClick = actions::startAutoCaptions,
            modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.screen, vertical = spacing.md),
            enabled = sheet.canStart,
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    val spacing = FrameflowTheme.spacing
    Text(
        text = text,
        modifier = Modifier.padding(start = spacing.screen, end = spacing.screen, bottom = spacing.xs),
        style = FrameflowTheme.typography.sectionLabel,
        color = FrameflowTheme.colors.textTertiary,
    )
}

/** One language: chosen with the whole line, its state at the end; one not on this phone cannot be chosen. */
@Composable
private fun LanguageRow(
    language: SpeechLanguage,
    name: String,
    selected: Boolean,
    downloading: Float?,
    failed: Boolean,
    onChoose: () -> Unit,
    onDownload: () -> Unit,
) {
    ChoiceRow(name, selected, enabled = language.state != EngineState.UNAVAILABLE, onChoose, failed) {
        when {
            downloading != null -> StateLabel(stringResource(R.string.editor_speech_percent, (downloading * PERCENT).roundToInt()))
            language.state == EngineState.READY -> StateLabel(stringResource(R.string.editor_speech_ready))
            language.state == EngineState.DOWNLOADING -> StateLabel(stringResource(R.string.editor_speech_downloading))
            language.state == EngineState.DOWNLOADABLE -> FfButton(
                text = stringResource(R.string.editor_speech_download),
                onClick = onDownload,
                style = FfButtonStyle.Secondary,
                compact = true,
            )
            else -> StateLabel(stringResource(R.string.editor_speech_not_on_this_phone))
        }
    }
}

/** A radio line chosen with the whole line, with what goes at its end. */
@Composable
private fun ChoiceRow(
    name: String,
    selected: Boolean,
    enabled: Boolean,
    onChoose: () -> Unit,
    failed: Boolean = false,
    end: @Composable () -> Unit = {},
) {
    val colors = FrameflowTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onChoose)
            .padding(horizontal = FrameflowTheme.spacing.screen - 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            modifier = Modifier.padding(horizontal = 12.dp),
            enabled = enabled,
            colors = RadioButtonDefaults.colors(
                selectedColor = colors.textPrimary,
                unselectedColor = colors.textTertiary,
                disabledSelectedColor = colors.textTertiary,
                disabledUnselectedColor = colors.textTertiary,
            ),
        )
        Column(Modifier.weight(1f).padding(vertical = FrameflowTheme.spacing.xs).padding(end = FrameflowTheme.spacing.sm)) {
            Text(
                text = name,
                style = FrameflowTheme.typography.body,
                color = if (enabled) colors.textPrimary else colors.textTertiary,
            )
            if (failed) {
                Text(
                    text = stringResource(R.string.editor_ai_download_failed),
                    style = FrameflowTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
            }
        }
        Box(Modifier.padding(end = 12.dp)) { end() }
    }
}

@Composable
private fun StateLabel(text: String) {
    Text(text, style = FrameflowTheme.typography.bodySmall, color = FrameflowTheme.colors.textTertiary)
}

private const val PERCENT = 100
