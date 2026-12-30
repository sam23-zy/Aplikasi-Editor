package com.frameflow.studio.feature.autoedit

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import com.frameflow.studio.core.ai.autoedit.AutoEditEngines
import com.frameflow.studio.core.ai.autoedit.NanoAvailability
import com.frameflow.studio.core.autoedit.ai.EditChoices
import com.frameflow.studio.core.autoedit.ai.EditEngine
import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.autoedit.plan.AutoEditStyle
import com.frameflow.studio.core.autoedit.plan.MusicChoice
import com.frameflow.studio.core.designsystem.component.FfListRow
import com.frameflow.studio.core.model.TimeFormat
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.ui.cloud.AddKeyLine

/** The open Setup [sheet], if any: one row per choice; choosing closes it. */
@Composable
internal fun SetupSheets(sheet: SetupSheet?, state: AiEditUiState, actions: AiEditActions, onDismiss: () -> Unit) {
    val choices = state.choices
    val aiChooses = stringResource(R.string.auto_edit_ai_chooses)
    when (sheet) {
        null -> Unit
        SetupSheet.AI -> state.engines?.let { engines ->
            ChoiceSheet(stringResource(R.string.auto_edit_ai), "sheet_ai", onDismiss) {
                EngineChoices(engines, state.engine, actions, onDismiss)
            }
        }
        SetupSheet.STYLE -> ChoiceSheet(stringResource(R.string.auto_edit_style), "sheet_style", onDismiss) {
            Choice(aiChooses, choices.style == null) { actions.setStyle(null); onDismiss() }
            AutoEditStyle.entries.forEach { style ->
                Choice(stringResource(style.label), choices.style == style) { actions.setStyle(style); onDismiss() }
            }
        }
        SetupSheet.ASPECT -> ChoiceSheet(stringResource(R.string.auto_edit_aspect), "sheet_aspect", onDismiss) {
            Choice(aiChooses, choices.aspect == null) { actions.setAspect(null); onDismiss() }
            EditChoices.ASPECTS.forEach { aspect ->
                Choice(aspectLabel(aspect), choices.aspect == aspect) { actions.setAspect(aspect); onDismiss() }
            }
        }
        SetupSheet.LENGTH -> ChoiceSheet(stringResource(R.string.auto_edit_length), "sheet_length", onDismiss) {
            Choice(aiChooses, choices.lengthS == null) { actions.setLength(null); onDismiss() }
            EditChoices.LENGTHS.forEach { seconds ->
                Choice(lengthLabel(seconds), choices.lengthS == seconds) { actions.setLength(seconds); onDismiss() }
            }
        }
        SetupSheet.MUSIC -> ChoiceSheet(stringResource(R.string.auto_edit_music), "sheet_music", onDismiss) {
            Choice(aiChooses, choices.music == null) { actions.setMusic(null); onDismiss() }
            MusicChoices(choices.music, onChoose = { actions.setMusic(it); onDismiss() }, onPhone = { actions.pickFromPhone(); onDismiss() })
        }
    }
}

/** The result's own sheets: its aspect and its music, changed without asking the AI again. */
internal enum class ResultSheet { ASPECT, MUSIC }

@Composable
internal fun ResultSheets(sheet: ResultSheet?, state: AiEditUiState, actions: AiEditActions, onDismiss: () -> Unit) {
    when (sheet) {
        null -> Unit
        ResultSheet.ASPECT -> ChoiceSheet(stringResource(R.string.auto_edit_aspect), "sheet_result_aspect", onDismiss) {
            EditChoices.ASPECTS.forEach { aspect ->
                Choice(aspectLabel(aspect), state.resultAspect == aspect) { actions.setResultAspect(aspect); onDismiss() }
            }
        }
        ResultSheet.MUSIC -> ChoiceSheet(stringResource(R.string.auto_edit_music), "sheet_result_music", onDismiss) {
            MusicChoices(state.resultMusic, onChoose = { actions.setResultMusic(it); onDismiss() }, onPhone = { actions.pickFromPhone(); onDismiss() })
        }
    }
}

/**
 * Gemini, by its model, or its key to add; and Gemini Nano: ready, to be downloaded first, or not
 * on this phone, which is shown but cannot be chosen.
 */
@Composable
private fun EngineChoices(engines: AutoEditEngines, engine: EditEngine?, actions: AiEditActions, onDismiss: () -> Unit) {
    if (engines.gemini) {
        Choice(engineLabel(EditEngine.GEMINI, engines.geminiModel), engine == EditEngine.GEMINI) {
            actions.setEngine(EditEngine.GEMINI)
            onDismiss()
        }
    } else {
        AddKeyLine(
            provider = AiProviderId.GEMINI,
            onOpenAiProviders = {
                onDismiss()
                actions.openAiProviders()
            },
        )
    }
    val nano = stringResource(R.string.auto_edit_nano)
    when (engines.nano) {
        NanoAvailability.READY -> Choice(nano, engine == EditEngine.NANO) {
            actions.setEngine(EditEngine.NANO)
            onDismiss()
        }
        NanoAvailability.DOWNLOAD_FIRST -> Choice(nano, engine == EditEngine.NANO, detail = stringResource(R.string.auto_edit_nano_download_first)) {
            actions.setEngine(EditEngine.NANO)
            onDismiss()
        }
        NanoAvailability.NOT_ON_THIS_PHONE -> FfListRow(
            title = nano,
            subtitle = stringResource(R.string.auto_edit_nano_not_here),
            modifier = Modifier.semantics(mergeDescendants = true) { disabled() },
            dimmed = true,
        )
    }
}

/** A song from the phone when one is chosen, the twelve tracks, From your phone… and None. */
@Composable
private fun MusicChoices(chosen: MusicChoice?, onChoose: (MusicChoice) -> Unit, onPhone: () -> Unit) {
    (chosen as? MusicChoice.Phone)?.let { song ->
        Choice(musicLabel(song), selected = true, detail = stringResource(R.string.auto_edit_phone_song)) { onChoose(song) }
    }
    MusicTrack.entries.forEach { track ->
        val choice = MusicChoice.Library(track.id)
        Choice(
            text = track.title,
            selected = chosen == choice,
            detail = stringResource(R.string.auto_edit_track_detail, track.bpm, TimeFormat.duration(track.durationUs)),
        ) { onChoose(choice) }
    }
    Choice(stringResource(R.string.auto_edit_from_phone), selected = false, onClick = onPhone)
    Choice(stringResource(R.string.auto_edit_none), chosen == MusicChoice.None) { onChoose(MusicChoice.None) }
}
