package com.frameflow.studio.feature.autoedit

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.autoedit.plan.AutoEditOptions
import com.frameflow.studio.core.autoedit.plan.AutoEditStyle
import com.frameflow.studio.core.autoedit.plan.Intensity
import com.frameflow.studio.core.autoedit.plan.ItemOrder
import com.frameflow.studio.core.autoedit.plan.MusicChoice
import com.frameflow.studio.core.autoedit.plan.TransitionSet
import com.frameflow.studio.core.designsystem.component.FfBottomSheet
import com.frameflow.studio.core.designsystem.component.FfListRow
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.TimeFormat

/** The option rows that open a sheet of choices. */
internal enum class OptionSheet { DURATION, MUSIC, ASPECT, TRANSITIONS, INTENSITY, ORDER }

/** The open [sheet], if any: one row per choice; choosing closes it. */
@Composable
internal fun OptionSheets(sheet: OptionSheet?, state: AutoEditUiState, actions: AutoEditActions, onDismiss: () -> Unit) {
    val options = state.options
    when (sheet) {
        null -> Unit
        OptionSheet.DURATION -> ChoiceSheet(stringResource(R.string.auto_edit_duration), "sheet_duration", onDismiss) {
            Choice(stringResource(R.string.auto_edit_auto), options.durationS == null) { actions.setDuration(null); onDismiss() }
            AutoEditOptions.DURATIONS.forEach { seconds ->
                Choice(stringResource(R.string.auto_edit_seconds, seconds), options.durationS == seconds) { actions.setDuration(seconds); onDismiss() }
            }
        }
        OptionSheet.MUSIC -> ChoiceSheet(stringResource(R.string.auto_edit_music), "sheet_music", onDismiss) {
            (state.music as? MusicChoice.Phone)?.let { song ->
                Choice(song.name, selected = true, detail = stringResource(R.string.auto_edit_phone_song), onClick = onDismiss)
            }
            MusicTrack.entries.forEach { track ->
                val choice = MusicChoice.Library(track.id)
                Choice(
                    text = track.title,
                    selected = state.music == choice,
                    detail = stringResource(R.string.auto_edit_track_detail, track.bpm, TimeFormat.duration(track.durationUs)),
                ) { actions.setMusic(choice); onDismiss() }
            }
            Choice(stringResource(R.string.auto_edit_from_phone), selected = false) { actions.pickFromPhone(); onDismiss() }
            // Music Sync cuts to the music, so it always has some.
            if (options.style != AutoEditStyle.MUSIC_SYNC) {
                Choice(stringResource(R.string.auto_edit_none), state.music == MusicChoice.None) { actions.setMusic(MusicChoice.None); onDismiss() }
            }
        }
        OptionSheet.ASPECT -> ChoiceSheet(stringResource(R.string.auto_edit_aspect), "sheet_aspect", onDismiss) {
            AspectChoice.entries.forEach { choice ->
                Choice(aspectLabel(choice), state.aspect == choice) { actions.setAspect(choice); onDismiss() }
            }
        }
        OptionSheet.TRANSITIONS -> ChoiceSheet(stringResource(R.string.auto_edit_transitions), "sheet_transitions", onDismiss) {
            TransitionSet.entries.forEach { set ->
                Choice(stringResource(set.label), options.transitions == set, detail = stringResource(set.detail)) { actions.setTransitions(set); onDismiss() }
            }
        }
        OptionSheet.INTENSITY -> ChoiceSheet(stringResource(R.string.auto_edit_intensity), "sheet_intensity", onDismiss) {
            Intensity.entries.forEach { level ->
                Choice(stringResource(level.label), options.intensity == level) { actions.setIntensity(level); onDismiss() }
            }
        }
        OptionSheet.ORDER -> ChoiceSheet(stringResource(R.string.auto_edit_order), "sheet_order", onDismiss) {
            ItemOrder.entries.forEach { order ->
                val detail = if (order == ItemOrder.BY_DATE) stringResource(R.string.auto_edit_order_date_detail) else null
                Choice(stringResource(order.label), options.order == order, detail = detail) { actions.setOrder(order); onDismiss() }
            }
        }
    }
}

@Composable
internal fun ChoiceSheet(title: String, tag: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    FfBottomSheet(onDismiss = onDismiss, title = title) {
        Column(Modifier.verticalScroll(rememberScrollState()).testTag(tag), content = content)
    }
}

/** One choice; the chosen one carries a check. */
@Composable
internal fun Choice(text: String, selected: Boolean, detail: String? = null, onClick: () -> Unit) {
    FfListRow(
        title = text,
        subtitle = detail,
        modifier = Modifier.semantics { this.selected = selected },
        trailing = if (selected) {
            { FfIconImage(FfIcons.Check, contentDescription = null, modifier = Modifier.size(20.dp), tint = FrameflowTheme.colors.accentText) }
        } else {
            null
        },
        onClick = onClick,
    )
}
