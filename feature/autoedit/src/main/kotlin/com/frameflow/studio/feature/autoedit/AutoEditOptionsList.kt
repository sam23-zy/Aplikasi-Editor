package com.frameflow.studio.feature.autoedit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.autoedit.plan.AutoEditOptions
import com.frameflow.studio.core.autoedit.plan.AutoEditStyle
import com.frameflow.studio.core.designsystem.component.FfChip
import com.frameflow.studio.core.designsystem.component.FfListRow
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import kotlinx.coroutines.flow.drop

/** The styles, one row of chips. */
@Composable
internal fun StyleRow(selected: AutoEditStyle, onSelect: (AutoEditStyle) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = FrameflowTheme.spacing.screen),
        horizontalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.sm),
    ) {
        AutoEditStyle.entries.forEach { style ->
            FfChip(
                text = stringResource(style.label),
                selected = style == selected,
                onClick = { onSelect(style) },
                modifier = Modifier.testTag(style.tag),
            )
        }
    }
}

/** The option rows (design §6.2), scrolling under the preview; a row opens its [OptionSheet]. */
@Composable
internal fun OptionsList(state: AutoEditUiState, actions: AutoEditActions, onOpen: (OptionSheet) -> Unit, modifier: Modifier = Modifier) {
    val options = state.options
    Column(modifier.verticalScroll(rememberScrollState())) {
        OptionRow(
            title = stringResource(R.string.auto_edit_duration),
            value = durationLabel(options.durationS, state.summary?.durationUs),
            tag = "option_duration",
            onClick = { onOpen(OptionSheet.DURATION) },
        )
        OptionRow(
            title = stringResource(R.string.auto_edit_music),
            value = state.musicName ?: stringResource(R.string.auto_edit_none),
            note = musicNote(state)?.let { stringResource(it) },
            tag = "option_music",
            onClick = { onOpen(OptionSheet.MUSIC) },
        )
        OptionRow(stringResource(R.string.auto_edit_aspect), aspectLabel(state.aspect), "option_aspect") { onOpen(OptionSheet.ASPECT) }
        OptionRow(stringResource(R.string.auto_edit_transitions), stringResource(options.transitions.label), "option_transitions") {
            onOpen(OptionSheet.TRANSITIONS)
        }
        OptionRow(stringResource(R.string.auto_edit_intensity), stringResource(options.intensity.label), "option_intensity") {
            onOpen(OptionSheet.INTENSITY)
        }
        SoundRow(checked = state.originalSound, onCheckedChange = actions.setOriginalSound)
        OptionRow(stringResource(R.string.auto_edit_order), stringResource(options.order.label), "option_order") { onOpen(OptionSheet.ORDER) }
        TitleField(title = options.title, onTitle = actions.setTitle)
        Spacer(Modifier.height(FrameflowTheme.spacing.lg))
    }
}

/** What the music row adds under its name: the music on its way, failed, or without a steady beat. */
private fun musicNote(state: AutoEditUiState): Int? = when (state.musicStatus) {
    MusicStatus.PREPARING -> R.string.auto_edit_preparing_music
    MusicStatus.FINDING_BEAT -> R.string.auto_edit_finding_beat
    MusicStatus.FAILED -> R.string.auto_edit_music_failed
    MusicStatus.READY -> if (state.weakBeat) R.string.auto_edit_weak_beat else null
    MusicStatus.NONE -> null
}

/** A row naming an option, with its [value] (cut short when long) and an arrow to its sheet. */
@Composable
internal fun OptionRow(title: String, value: String, tag: String, note: String? = null, onClick: () -> Unit) {
    val colors = FrameflowTheme.colors
    FfListRow(
        title = title,
        subtitle = note,
        modifier = Modifier.testTag(tag),
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = value,
                    modifier = Modifier.widthIn(max = 180.dp),
                    style = FrameflowTheme.typography.body,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                FfIconImage(FfIcons.ChevronRight, contentDescription = null, modifier = Modifier.size(20.dp), tint = colors.textTertiary)
            }
        },
        onClick = onClick,
    )
}

@Composable
private fun SoundRow(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val colors = FrameflowTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .testTag("option_sound")
            .heightIn(min = 56.dp)
            .padding(horizontal = FrameflowTheme.spacing.screen, vertical = FrameflowTheme.spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.auto_edit_original_sound),
            modifier = Modifier.weight(1f),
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

/** The edit's title, kept to [AutoEditOptions.MAX_TITLE] characters: a longer paste keeps its start. */
@Composable
private fun TitleField(title: String, onTitle: (String) -> Unit) {
    val colors = FrameflowTheme.colors
    val field = rememberTextFieldState(title)
    val latest by rememberUpdatedState(onTitle)
    val label = stringResource(R.string.auto_edit_title_row)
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
                Text(stringResource(R.string.auto_edit_title_hint), style = FrameflowTheme.typography.body, color = colors.textTertiary)
            }
            BasicTextField(
                state = field,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("option_title")
                    .semantics { contentDescription = label },
                inputTransformation = KeepFirst(AutoEditOptions.MAX_TITLE),
                lineLimits = TextFieldLineLimits.SingleLine,
                textStyle = FrameflowTheme.typography.body.copy(color = colors.textPrimary),
                cursorBrush = SolidColor(colors.textPrimary),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            )
        }
    }
}

/** Keeps the first [limit] characters of what is typed or pasted, never splitting a character in two. */
internal class KeepFirst(private val limit: Int) : InputTransformation {
    override fun TextFieldBuffer.transformInput() {
        if (length <= limit) return
        var end = limit
        if (Character.isHighSurrogate(charAt(end - 1))) end--
        replace(end, length, "")
    }
}
