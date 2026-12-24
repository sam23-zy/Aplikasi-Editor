package com.frameflow.studio.feature.autoedit.template

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.autoedit.plan.MusicChoice
import com.frameflow.studio.core.autoedit.template.TemplateBuilder
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.TextClip
import com.frameflow.studio.core.model.TimeFormat
import com.frameflow.studio.feature.autoedit.Choice
import com.frameflow.studio.feature.autoedit.ChoiceSheet
import com.frameflow.studio.feature.autoedit.KeepFirst
import com.frameflow.studio.feature.autoedit.R
import kotlinx.coroutines.flow.drop

/** The rows of the template result screen that open a sheet. */
internal enum class ResultSheet { TEXTS, MUSIC, DURATION }

/** The open [sheet], if any. A choice closes its sheet; the texts sheet stays open while typing. */
@Composable
internal fun ResultSheets(sheet: ResultSheet?, state: TemplateResultUiState, actions: TemplateResultActions, onDismiss: () -> Unit) {
    when (sheet) {
        null -> Unit
        ResultSheet.TEXTS -> ChoiceSheet(stringResource(R.string.template_result_texts), "sheet_texts", onDismiss) {
            state.texts.forEachIndexed { index, entry -> TextEntryField(index, entry, actions.setText) }
            Spacer(Modifier.height(FrameflowTheme.spacing.lg))
        }
        ResultSheet.MUSIC -> MusicSheet(state, actions, onDismiss)
        ResultSheet.DURATION -> ChoiceSheet(stringResource(R.string.auto_edit_duration), "sheet_duration", onDismiss) {
            TemplateBuilder.SCALES.zip(state.scaleLengthsUs).forEach { (scale, lengthUs) ->
                Choice(scaleLabel(scale, lengthUs), selected = scale == state.scale) { actions.setScale(scale); onDismiss() }
            }
        }
    }
}

/**
 * The template's own track first, said to be the template's; the other library tracks; a song
 * from the phone; and no music. A phone song already chosen leads the list.
 */
@Composable
private fun MusicSheet(state: TemplateResultUiState, actions: TemplateResultActions, onDismiss: () -> Unit) {
    val own = state.templateTrackId?.let(MusicTrack::byId)
    ChoiceSheet(stringResource(R.string.auto_edit_music), "sheet_music", onDismiss) {
        (state.music as? MusicChoice.Phone)?.let { song ->
            Choice(song.name, selected = true, detail = stringResource(R.string.auto_edit_phone_song), onClick = onDismiss)
        }
        own?.let { track -> TrackChoice(track, state.music, stringResource(R.string.template_result_template_music), actions, onDismiss) }
        MusicTrack.entries.filter { it != own }.forEach { track ->
            val detail = stringResource(R.string.auto_edit_track_detail, track.bpm, TimeFormat.duration(track.durationUs))
            TrackChoice(track, state.music, detail, actions, onDismiss)
        }
        Choice(stringResource(R.string.auto_edit_from_phone), selected = false) { actions.pickFromPhone(); onDismiss() }
        Choice(stringResource(R.string.template_result_no_music), state.music == MusicChoice.None) {
            actions.setMusic(MusicChoice.None)
            onDismiss()
        }
    }
}

@Composable
private fun TrackChoice(track: MusicTrack, chosen: MusicChoice, detail: String, actions: TemplateResultActions, onDismiss: () -> Unit) {
    val choice = MusicChoice.Library(track.id)
    Choice(text = track.title, selected = chosen == choice, detail = detail) { actions.setMusic(choice); onDismiss() }
}

/**
 * Text [index], labelled with the template's own words for it, holding what the person put in
 * their place, up to [TextClip.MAX_TEXT] characters. Each change goes to [onText] as typed.
 */
@Composable
private fun TextEntryField(index: Int, entry: TextEntry, onText: (index: Int, text: String) -> Unit) {
    val colors = FrameflowTheme.colors
    val field = rememberTextFieldState(entry.value)
    val latest by rememberUpdatedState(onText)
    LaunchedEffect(field) {
        snapshotFlow { field.text.toString() }.drop(1).collect { latest(index, it) }
    }
    Column(Modifier.padding(horizontal = FrameflowTheme.spacing.screen, vertical = FrameflowTheme.spacing.sm)) {
        Text(
            text = entry.placeholder,
            style = FrameflowTheme.typography.bodySmall,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(FrameflowTheme.spacing.xs))
        Box(
            Modifier
                .fillMaxWidth()
                .background(colors.surface1, FrameflowTheme.shapes.medium)
                .border(1.dp, colors.hairline, FrameflowTheme.shapes.medium)
                .padding(12.dp),
        ) {
            BasicTextField(
                state = field,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("template_text_$index")
                    .semantics { contentDescription = entry.placeholder },
                inputTransformation = KeepFirst(TextClip.MAX_TEXT),
                lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 1, maxHeightInLines = 3),
                textStyle = FrameflowTheme.typography.body.copy(color = colors.textPrimary),
                cursorBrush = SolidColor(colors.textPrimary),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
        }
    }
}
