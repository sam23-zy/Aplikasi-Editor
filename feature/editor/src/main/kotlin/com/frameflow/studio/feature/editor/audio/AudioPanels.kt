package com.frameflow.studio.feature.editor.audio

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.component.FfIconButton
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.audio.Sound
import com.frameflow.studio.core.model.TimeFormat
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.ToolButton
import com.frameflow.studio.feature.editor.ToolPanel
import com.frameflow.studio.feature.editor.lengthLabel

/** Where sound comes from: music on the phone, the built-in sounds, or a voice-over. */
@Composable
internal fun AudioMenuPanel(
    onMusic: () -> Unit,
    onSounds: () -> Unit,
    onRecord: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ToolPanel(title = stringResource(R.string.editor_audio_title), onDone = onDone, modifier = modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            ToolButton(FfIcons.Music, stringResource(R.string.editor_audio_music), onMusic)
            ToolButton(FfIcons.SoundEffects, stringResource(R.string.editor_audio_sounds), onSounds)
            ToolButton(FfIcons.Mic, stringResource(R.string.editor_audio_record), onRecord)
        }
    }
}

/** The built-in sounds, each heard with its play button and added at the playhead with +. */
@Composable
internal fun SoundsPanel(
    playing: Sound?,
    onPlay: (Sound) -> Unit,
    onAdd: (Sound) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ToolPanel(title = stringResource(R.string.editor_sounds_title), onDone = onDone, modifier = modifier) {
        // About four rows show; the rest scroll, so the preview keeps its room.
        Column(Modifier.heightIn(max = 208.dp).verticalScroll(rememberScrollState())) {
            for (sound in Sound.entries) SoundRow(sound, playing = sound == playing, onPlay = onPlay, onAdd = onAdd)
        }
    }
}

@Composable
private fun SoundRow(sound: Sound, playing: Boolean, onPlay: (Sound) -> Unit, onAdd: (Sound) -> Unit) {
    val colors = FrameflowTheme.colors
    val name = stringResource(sound.label)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("sound_${sound.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FfIconButton(
            icon = if (playing) FfIcons.Stop else FfIcons.Play,
            contentDescription = stringResource(if (playing) R.string.editor_sound_stop else R.string.editor_sound_play, name),
            onClick = { onPlay(sound) },
            tint = if (playing) colors.accentText else colors.textPrimary,
        )
        Text(
            text = name,
            modifier = Modifier.weight(1f),
            style = FrameflowTheme.typography.body,
            color = colors.textPrimary,
            maxLines = 1,
        )
        Text(
            text = lengthLabel(sound.durationUs),
            style = FrameflowTheme.typography.numeric,
            color = colors.textSecondary,
        )
        FfIconButton(
            icon = FfIcons.Add,
            contentDescription = stringResource(R.string.editor_sound_add, name),
            onClick = { onAdd(sound) },
            tint = colors.textPrimary,
        )
    }
}

/**
 * A voice-over: Record starts at the playhead, with the video playing silently, and Stop puts the
 * take on a sound lane where it started. While it records only Stop and Cancel work. Without the
 * microphone it says why, with a way to allow it.
 */
@Composable
internal fun RecordPanel(
    recording: RecordingUi?,
    canReduceNoise: Boolean,
    microphone: MicAccess,
    onRecord: (reduceNoise: Boolean) -> Unit,
    onAllowMicrophone: () -> Unit,
    onOpenSettings: () -> Unit,
    onStop: () -> Unit,
    onCancel: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var reduceNoise by rememberSaveable { mutableStateOf(true) }
    ToolPanel(
        title = stringResource(R.string.editor_record_title),
        onDone = onDone.takeIf { recording == null },
        modifier = modifier,
    ) {
        when {
            recording != null -> Recording(recording, onStop = onStop, onCancel = onCancel)
            microphone == MicAccess.REFUSED -> Explanation(
                message = stringResource(R.string.editor_microphone_needed),
                action = stringResource(R.string.editor_microphone_allow),
                onAction = onAllowMicrophone,
            )
            microphone == MicAccess.BLOCKED -> Explanation(
                message = stringResource(R.string.editor_microphone_blocked),
                action = stringResource(R.string.editor_open_settings),
                onAction = onOpenSettings,
            )
            else -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.md)) {
                    RecordButton(onClick = { onRecord(canReduceNoise && reduceNoise) })
                    Text(
                        text = stringResource(R.string.editor_record_hint),
                        modifier = Modifier.weight(1f),
                        style = FrameflowTheme.typography.bodySmall,
                        color = FrameflowTheme.colors.textSecondary,
                    )
                }
                if (canReduceNoise) {
                    SwitchRow(
                        text = stringResource(R.string.editor_record_reduce_noise),
                        checked = reduceNoise,
                        onCheckedChange = { reduceNoise = it },
                    )
                }
            }
        }
    }
}

@Composable
private fun RecordButton(onClick: () -> Unit) {
    val description = stringResource(R.string.editor_record_start)
    Box(
        Modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(FrameflowTheme.colors.danger)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        FfIconImage(FfIcons.Mic, contentDescription = null, modifier = Modifier.size(28.dp), tint = Color.White)
    }
}

@Composable
private fun Recording(recording: RecordingUi, onStop: () -> Unit, onCancel: () -> Unit) {
    val colors = FrameflowTheme.colors
    val spacing = FrameflowTheme.spacing
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.md)) {
        Box(
            Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(colors.danger),
        )
        Text(
            text = TimeFormat.duration(recording.elapsedUs),
            style = FrameflowTheme.typography.timecode,
            color = colors.textPrimary,
        )
        LevelMeter(recording.level, Modifier.weight(1f))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
        FfButton(text = stringResource(R.string.editor_record_stop), onClick = onStop, icon = FfIcons.Stop, compact = true)
        FfButton(text = stringResource(R.string.editor_record_cancel), onClick = onCancel, style = FfButtonStyle.Ghost, compact = true)
    }
}

/** How loud the microphone is now, as a bar. */
@Composable
private fun LevelMeter(level: Float, modifier: Modifier = Modifier) {
    val colors = FrameflowTheme.colors
    val description = stringResource(R.string.editor_record_level)
    val shown = level.coerceIn(0f, 1f)
    Box(
        modifier
            .height(6.dp)
            .clip(CircleShape)
            .background(colors.surface3)
            .clearAndSetSemantics {
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(shown, 0f..1f)
            },
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(shown)
                .background(colors.accent),
        )
    }
}

@Composable
private fun Explanation(message: String, action: String, onAction: () -> Unit) {
    Text(
        text = message,
        style = FrameflowTheme.typography.bodySmall,
        color = FrameflowTheme.colors.textSecondary,
    )
    FfButton(text = action, onClick = onAction, style = FfButtonStyle.Secondary, compact = true)
}

/** A line of text that turns a setting on and off, the whole line being the switch. */
@Composable
private fun SwitchRow(text: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val colors = FrameflowTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(FrameflowTheme.shapes.small)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = FrameflowTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FfIconImage(FfIcons.SoundEffects, contentDescription = null, modifier = Modifier.size(20.dp), tint = colors.textSecondary)
        Text(
            text = text,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = FrameflowTheme.spacing.sm),
            style = FrameflowTheme.typography.body,
            color = colors.textPrimary,
        )
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onAccent,
                checkedTrackColor = colors.accent,
                uncheckedThumbColor = colors.textSecondary,
                uncheckedTrackColor = colors.surface3,
                uncheckedBorderColor = colors.hairline,
            ),
        )
    }
}
