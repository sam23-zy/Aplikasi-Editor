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
import com.frameflow.studio.core.designsystem.component.FfBottomSheet
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ai.EngineState
import com.frameflow.studio.feature.editor.AutoCaptionsUi
import com.frameflow.studio.feature.editor.EditorActions
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.SwitchRow
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The Auto captions sheet: the languages captions can listen in, each with its state on this
 * phone and a Download for one not yet here, Replace when the project has captions, and Start.
 */
@Composable
internal fun AutoCaptionsSheet(sheet: AutoCaptionsUi, actions: EditorActions, modifier: Modifier = Modifier) {
    val spacing = FrameflowTheme.spacing
    FfBottomSheet(
        onDismiss = actions::closeAutoCaptions,
        modifier = modifier,
        title = stringResource(R.string.editor_auto_captions),
        subtitle = stringResource(R.string.editor_auto_captions_privacy),
    ) {
        Text(
            text = stringResource(R.string.editor_auto_captions_language),
            modifier = Modifier.padding(start = spacing.screen, end = spacing.screen, bottom = spacing.xs),
            style = FrameflowTheme.typography.sectionLabel,
            color = FrameflowTheme.colors.textTertiary,
        )
        val shownIn = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
        sheet.languages.forEach { language ->
            LanguageRow(
                language = language,
                name = speechLanguageName(language.tag, shownIn),
                selected = language.tag == sheet.selected,
                downloading = sheet.downloading[language.tag],
                failed = language.tag == sheet.downloadFailed,
                onChoose = { actions.chooseCaptionLanguage(language.tag) },
                onDownload = { actions.downloadCaptionLanguage(language.tag) },
            )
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
    val colors = FrameflowTheme.colors
    val usable = language.state != EngineState.UNAVAILABLE
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .selectable(selected = selected, enabled = usable, role = Role.RadioButton, onClick = onChoose)
            .padding(horizontal = FrameflowTheme.spacing.screen - 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            modifier = Modifier.padding(horizontal = 12.dp),
            enabled = usable,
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
                color = if (usable) colors.textPrimary else colors.textTertiary,
            )
            if (failed) {
                Text(
                    text = stringResource(R.string.editor_ai_download_failed),
                    style = FrameflowTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
            }
        }
        Box(Modifier.padding(end = 12.dp)) {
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
}

@Composable
private fun StateLabel(text: String) {
    Text(text, style = FrameflowTheme.typography.bodySmall, color = FrameflowTheme.colors.textTertiary)
}

/** A speech language's name, as the app shows its words: "Malay" in English, "Melayu" in Malay. */
internal fun speechLanguageName(tag: String, shownIn: Locale): String {
    val locale = Locale.forLanguageTag(tag)
    val name = locale.getDisplayLanguage(shownIn).ifBlank { tag }
    return name.replaceFirstChar { if (it.isLowerCase()) it.titlecase(shownIn) else it.toString() }
}

private const val PERCENT = 100
