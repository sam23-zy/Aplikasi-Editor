package com.frameflow.studio.feature.editor.audio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.component.FfSpinner
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.ui.voice.VoicePicker
import com.frameflow.studio.core.ui.voice.VoiceRates
import com.frameflow.studio.core.ui.voice.VoiceTextField
import com.frameflow.studio.core.ui.voice.rememberVoiceDraft
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.ToolPanel
import com.frameflow.studio.feature.editor.VoiceoverUi

/**
 * Words for a voice to say, which of the phone's voices says them, and how fast and how high:
 * heard with Preview, put at the playhead with Add.
 */
@Composable
internal fun VoiceoverPanel(
    voiceover: VoiceoverUi,
    onPreview: (text: String, voiceId: String, speed: Float, pitch: Float) -> Unit,
    onStop: () -> Unit,
    onAdd: (text: String, voiceId: String, speed: Float, pitch: Float) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = FrameflowTheme.spacing
    ToolPanel(title = stringResource(R.string.editor_voiceover_title), onDone = onDone, modifier = modifier) {
        val voices = voiceover.voices
        if (voices == null) {
            Row(
                modifier = Modifier.padding(vertical = spacing.md),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                FfSpinner()
                Text(
                    text = stringResource(R.string.editor_voiceover_finding_voices),
                    style = FrameflowTheme.typography.body,
                    color = FrameflowTheme.colors.textSecondary,
                )
            }
            return@ToolPanel
        }
        val draft = rememberVoiceDraft(voices.voices, voiceover.voiceId)
        // The words take what room they need; the rest scrolls, so the preview keeps its room.
        Column(
            modifier = Modifier
                .heightIn(max = PANEL_MAX_HEIGHT)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            VoiceTextField(draft, minLines = 2, maxLines = 3)
            VoicePicker(voices.voices, selected = draft.voiceId, onSelect = { draft.voiceId = it })
            VoiceRates(draft)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                val voiceId = draft.voiceId
                if (voiceover.speaking) {
                    FfButton(
                        text = stringResource(R.string.editor_voiceover_stop),
                        onClick = onStop,
                        modifier = Modifier.weight(1f),
                        style = FfButtonStyle.Secondary,
                        icon = FfIcons.Stop,
                    )
                } else {
                    FfButton(
                        text = stringResource(R.string.editor_voiceover_preview),
                        onClick = { if (voiceId != null) onPreview(draft.words, voiceId, draft.speed, draft.pitch) },
                        modifier = Modifier.weight(1f),
                        style = FfButtonStyle.Secondary,
                        icon = FfIcons.Play,
                        enabled = draft.canSpeak,
                    )
                }
                FfButton(
                    text = stringResource(R.string.editor_voiceover_add),
                    onClick = { if (voiceId != null) onAdd(draft.words, voiceId, draft.speed, draft.pitch) },
                    modifier = Modifier.weight(1f),
                    icon = FfIcons.Add,
                    enabled = draft.canSpeak,
                )
            }
        }
    }
}

private val PANEL_MAX_HEIGHT = 320.dp
