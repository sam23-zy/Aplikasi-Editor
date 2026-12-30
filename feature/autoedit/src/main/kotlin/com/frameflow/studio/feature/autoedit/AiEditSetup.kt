package com.frameflow.studio.feature.autoedit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.ai.autoedit.NanoAvailability
import com.frameflow.studio.core.autoedit.ai.EditChoices
import com.frameflow.studio.core.autoedit.ai.EditEngine
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.TimeFormat
import com.frameflow.studio.core.ui.MediaThumbnail
import kotlinx.coroutines.flow.drop

/** Setup's rows that open a sheet of choices. */
internal enum class SetupSheet { AI, STYLE, ASPECT, LENGTH, MUSIC }

/**
 * What the person asks the AI for (design §4.3): the clips, a description, the AI, style,
 * aspect, length and music, and Make, with a line saying what goes where.
 */
@Composable
internal fun AiEditSetup(state: AiEditUiState, actions: AiEditActions) {
    var sheet by rememberSaveable { mutableStateOf<SetupSheet?>(null) }
    val choices = state.choices
    val aiChooses = stringResource(R.string.auto_edit_ai_chooses)
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding(),
    ) {
        ClipStrip(state)
        DescriptionField(choices.description, actions.setDescription)
        // The AI row waits until it is known which AI this phone can use.
        state.engines?.let { engines ->
            val nanoNote = if (state.engine == EditEngine.NANO && engines.nano == NanoAvailability.DOWNLOAD_FIRST) {
                stringResource(R.string.auto_edit_nano_download_first)
            } else {
                null
            }
            OptionRow(
                title = stringResource(R.string.auto_edit_ai),
                value = state.engine?.let { engineLabel(it, engines.geminiModel) }.orEmpty(),
                tag = "auto_edit_row_ai",
                note = nanoNote,
                onClick = { sheet = SetupSheet.AI },
            )
        }
        OptionRow(
            title = stringResource(R.string.auto_edit_style),
            value = choices.style?.let { stringResource(it.label) } ?: aiChooses,
            tag = "auto_edit_row_style",
            onClick = { sheet = SetupSheet.STYLE },
        )
        OptionRow(
            title = stringResource(R.string.auto_edit_aspect),
            value = choices.aspect?.let { aspectLabel(it) } ?: aiChooses,
            tag = "auto_edit_row_aspect",
            onClick = { sheet = SetupSheet.ASPECT },
        )
        OptionRow(
            title = stringResource(R.string.auto_edit_length),
            value = choices.lengthS?.let { lengthLabel(it) } ?: aiChooses,
            tag = "auto_edit_row_length",
            onClick = { sheet = SetupSheet.LENGTH },
        )
        OptionRow(
            title = stringResource(R.string.auto_edit_music),
            value = choices.music?.let { musicLabel(it) } ?: aiChooses,
            tag = "auto_edit_row_music",
            note = musicNote(state.musicStatus),
            onClick = { sheet = SetupSheet.MUSIC },
        )
        Spacer(Modifier.height(FrameflowTheme.spacing.lg))
        MakeButton(state.engine, actions.make)
    }
    SetupSheets(sheet, state, actions, onDismiss = { sheet = null })
}

/** What Setup says of the music while a song is made ready; nothing otherwise. */
@Composable
internal fun musicNote(status: MusicStatus): String? = when (status) {
    MusicStatus.PREPARING -> stringResource(R.string.auto_edit_preparing_music)
    MusicStatus.FINDING_BEAT -> stringResource(R.string.auto_edit_finding_beat)
    MusicStatus.NONE, MusicStatus.READY, MusicStatus.FAILED -> null
}

/** Small pictures of the first clips, then "5 clips · 2:14" (and how many were left out). */
@Composable
private fun ClipStrip(state: AiEditUiState) {
    val colors = FrameflowTheme.colors
    val clips = pluralStringResource(R.plurals.auto_edit_clips, state.itemCount, state.itemCount)
    val length = TimeFormat.duration(state.totalUs)
    val summary = if (state.unreadable == 0) {
        stringResource(R.string.auto_edit_summary, clips, length)
    } else {
        stringResource(R.string.auto_edit_summary_left_out, clips, length, pluralStringResource(R.plurals.auto_edit_left_out, state.unreadable, state.unreadable))
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = FrameflowTheme.spacing.screen, vertical = FrameflowTheme.spacing.sm)
            .background(colors.surface1, FrameflowTheme.shapes.medium)
            .padding(FrameflowTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.xs),
    ) {
        state.thumbnails.forEach { clip ->
            MediaThumbnail(
                uri = clip.uri,
                kind = clip.kind,
                rotationDegrees = clip.rotationDegrees,
                sizePx = THUMBNAIL_PX,
                modifier = Modifier
                    .testTag("auto_edit_thumbnail")
                    .size(THUMBNAIL_DP.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.surface3),
            )
        }
        Spacer(Modifier.weight(1f))
        Text(
            text = summary,
            style = FrameflowTheme.typography.bodySmall,
            color = colors.textSecondary,
            textAlign = TextAlign.End,
        )
    }
}

/** What the person wants, in their words, cut at [EditChoices.DESCRIPTION_MAX] characters as typed. */
@Composable
private fun DescriptionField(description: String, onDescription: (String) -> Unit) {
    val colors = FrameflowTheme.colors
    val field = rememberTextFieldState(description)
    val latest by rememberUpdatedState(onDescription)
    val label = stringResource(R.string.auto_edit_description)
    LaunchedEffect(field) {
        snapshotFlow { field.text.toString() }.drop(1).collect { latest(it) }
    }
    Column(Modifier.padding(horizontal = FrameflowTheme.spacing.screen, vertical = FrameflowTheme.spacing.md)) {
        Text(label, style = FrameflowTheme.typography.body, color = colors.textPrimary)
        Spacer(Modifier.height(FrameflowTheme.spacing.sm))
        Box(
            Modifier
                .fillMaxWidth()
                .background(colors.surface1, FrameflowTheme.shapes.medium)
                .border(1.dp, colors.hairline, FrameflowTheme.shapes.medium)
                .padding(12.dp),
        ) {
            if (field.text.isEmpty()) {
                Text(stringResource(R.string.auto_edit_description_hint), style = FrameflowTheme.typography.body, color = colors.textTertiary)
            }
            BasicTextField(
                state = field,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("auto_edit_description")
                    .semantics { contentDescription = label },
                inputTransformation = KeepFirst(EditChoices.DESCRIPTION_MAX),
                lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 2, maxHeightInLines = 5),
                textStyle = FrameflowTheme.typography.body.copy(color = colors.textPrimary),
                cursorBrush = SolidColor(colors.textPrimary),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
        }
        Text(
            text = stringResource(R.string.auto_edit_description_count, field.text.length, EditChoices.DESCRIPTION_MAX),
            modifier = Modifier
                .align(Alignment.End)
                .padding(top = FrameflowTheme.spacing.xs),
            style = FrameflowTheme.typography.caption,
            color = colors.textTertiary,
        )
    }
}

/** Make, held until it is known which AI makes the edit, and the line saying what goes where. */
@Composable
private fun MakeButton(engine: EditEngine?, onMake: () -> Unit) {
    val colors = FrameflowTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = FrameflowTheme.spacing.screen, vertical = FrameflowTheme.spacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        FfButton(
            text = stringResource(R.string.auto_edit_make),
            onClick = onMake,
            modifier = Modifier.fillMaxWidth().testTag("auto_edit_make"),
            enabled = engine != null,
        )
        val line = when (engine) {
            EditEngine.GEMINI -> stringResource(R.string.auto_edit_sends_gemini)
            EditEngine.NANO -> stringResource(R.string.auto_edit_sends_nothing)
            null -> null
        }
        if (line != null) {
            Spacer(Modifier.height(FrameflowTheme.spacing.sm))
            Text(line, style = FrameflowTheme.typography.bodySmall, color = colors.textSecondary, textAlign = TextAlign.Center)
        }
    }
}

private const val THUMBNAIL_DP = 36
private const val THUMBNAIL_PX = 144
