package com.frameflow.studio.core.ui.voice

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLengthReject
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.ai.engine.OfflineVoice
import com.frameflow.studio.core.ai.engine.VoiceRequest
import com.frameflow.studio.core.designsystem.component.FfChip
import com.frameflow.studio.core.designsystem.component.FfSlider
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.ui.R
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

/**
 * A voiceover as it is being set: the words, the voice, and how fast and how high it speaks. It is
 * kept when the screen turns.
 */
@Stable
class VoiceDraft internal constructor(text: String, voiceId: String?, speed: Float, pitch: Float) {
    val text = TextFieldState(text)
    var voiceId: String? by mutableStateOf(voiceId)
    var speed: Float by mutableFloatStateOf(speed)
    var pitch: Float by mutableFloatStateOf(pitch)

    /** The words as they will be spoken. */
    val words: String get() = text.text.toString()

    /** Some words, no more than the limit, and a voice to say them. */
    val canSpeak: Boolean get() = voiceId != null && words.isNotBlank() && words.trim().length <= VoiceRequest.MAX_TEXT

    internal companion object {
        val Saver: Saver<VoiceDraft, Any> = listSaver(
            save = { listOf(it.words, it.voiceId.orEmpty(), it.speed, it.pitch) },
            restore = { VoiceDraft(it[0] as String, (it[1] as String).ifEmpty { null }, it[2] as Float, it[3] as Float) },
        )
    }
}

/**
 * A new draft, kept across turns of the screen, at normal speed and pitch with [defaultVoiceId]; a
 * voice that is no longer among [voices] gives way to the default.
 */
@Composable
fun rememberVoiceDraft(voices: List<OfflineVoice>, defaultVoiceId: String?): VoiceDraft {
    val draft = rememberSaveable(saver = VoiceDraft.Saver) { VoiceDraft("", defaultVoiceId, 1f, 1f) }
    LaunchedEffect(voices, defaultVoiceId) {
        if (voices.none { it.id == draft.voiceId }) draft.voiceId = defaultVoiceId
    }
    return draft
}

/** The words to speak, up to the limit, with how many are used so far. */
@Composable
fun VoiceTextField(draft: VoiceDraft, modifier: Modifier = Modifier, minLines: Int = 2, maxLines: Int = 4) {
    val colors = FrameflowTheme.colors
    val label = stringResource(R.string.voice_text_label)
    Column(modifier) {
        BasicTextField(
            state = draft.text,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("voice_text")
                .semantics { contentDescription = label }
                .background(colors.surface1, FrameflowTheme.shapes.medium)
                .border(1.dp, colors.hairline, FrameflowTheme.shapes.medium)
                .padding(12.dp),
            // Characters, as the engine counts them: more are not taken.
            inputTransformation = InputTransformation.maxLengthReject(VoiceRequest.MAX_TEXT),
            lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = minLines, maxHeightInLines = maxLines),
            textStyle = FrameflowTheme.typography.body.copy(color = colors.textPrimary),
            cursorBrush = SolidColor(colors.textPrimary),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            decorator = TextFieldDecorator { field ->
                Box {
                    if (draft.text.text.isEmpty()) Text(label, style = FrameflowTheme.typography.body, color = colors.textTertiary)
                    field()
                }
            },
        )
        Text(
            text = stringResource(R.string.voice_text_count, draft.text.text.length, VoiceRequest.MAX_TEXT),
            modifier = Modifier
                .align(Alignment.End)
                .padding(top = FrameflowTheme.spacing.xs),
            style = FrameflowTheme.typography.caption,
            color = colors.textTertiary,
        )
    }
}

/**
 * The phone's offline [voices], grouped by language: each language's name, then its voices, in one
 * row that scrolls, starting at the [selected] one. Each voice is read out by its full name.
 */
@Composable
fun VoicePicker(voices: List<OfflineVoice>, selected: String?, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    val spacing = FrameflowTheme.spacing
    val items = remember(voices) { pickerItems(voices) }
    val row = rememberLazyListState()
    // A phone can hold many languages: the chosen voice's language starts the row as it first shows.
    LaunchedEffect(items) {
        val at = items.indexOfFirst { it is PickerItem.OfVoice && it.voice.id == selected }
        val language = items.subList(0, at.coerceAtLeast(0)).indexOfLast { it is PickerItem.Language }
        if (language > 0) row.scrollToItem(language)
    }
    LazyRow(
        modifier = modifier,
        state = row,
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(items, key = { it.key }) { item ->
            when (item) {
                is PickerItem.Language -> Text(
                    text = item.name,
                    modifier = Modifier.padding(start = if (item.first) 0.dp else spacing.sm),
                    style = FrameflowTheme.typography.caption,
                    color = FrameflowTheme.colors.textSecondary,
                )
                is PickerItem.OfVoice -> FfChip(
                    text = stringResource(R.string.voice_number, item.number),
                    selected = item.voice.id == selected,
                    onClick = { onSelect(item.voice.id) },
                    modifier = Modifier.semantics { contentDescription = item.voice.displayName },
                )
            }
        }
    }
}

/** A language's name, or one of its voices, [number] among them. */
private sealed interface PickerItem {
    val key: String

    data class Language(val name: String, val first: Boolean) : PickerItem {
        override val key: String get() = "language:$name"
    }

    data class OfVoice(val voice: OfflineVoice, val number: Int) : PickerItem {
        override val key: String get() = "voice:${voice.id}"
    }
}

/** "English (United States) 2" is the second voice of "English (United States)"; the voices come grouped so. */
private fun pickerItems(voices: List<OfflineVoice>): List<PickerItem> {
    val items = mutableListOf<PickerItem>()
    var language: String? = null
    for (voice in voices) {
        val name = voice.displayName.substringBeforeLast(' ')
        if (name != language) {
            items += PickerItem.Language(name, first = language == null)
            language = name
        }
        val number = voice.displayName.substringAfterLast(' ').toIntOrNull() ?: (items.count { it is PickerItem.OfVoice && it.voice.displayName.startsWith(name) } + 1)
        items += PickerItem.OfVoice(voice, number)
    }
    return items
}

/** How fast and how high the voice speaks, each 0.5 to 2 times, in tenths. */
@Composable
fun VoiceRates(draft: VoiceDraft, modifier: Modifier = Modifier) {
    Column(modifier) {
        Rate(R.string.voice_speed, draft.speed) { draft.speed = it }
        Rate(R.string.voice_pitch, draft.pitch) { draft.pitch = it }
    }
}

@Composable
private fun Rate(@StringRes label: Int, value: Float, onValue: (Float) -> Unit) {
    val name = stringResource(label)
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val shown = stringResource(R.string.voice_rate, tenths(locale).format(value))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = name,
            modifier = Modifier.width(72.dp),
            style = FrameflowTheme.typography.bodySmall,
            color = FrameflowTheme.colors.textSecondary,
        )
        FfSlider(
            value = value,
            onValueChange = { onValue(((it * TENTHS).roundToInt() / TENTHS).coerceIn(VoiceRequest.MIN_RATE, VoiceRequest.MAX_RATE)) },
            contentDescription = name,
            modifier = Modifier.weight(1f),
            valueText = shown,
            valueRange = VoiceRequest.MIN_RATE..VoiceRequest.MAX_RATE,
        )
        Text(
            text = shown,
            modifier = Modifier
                .width(48.dp)
                .padding(start = FrameflowTheme.spacing.sm),
            style = FrameflowTheme.typography.numeric,
            color = FrameflowTheme.colors.textPrimary,
        )
    }
}

private fun tenths(locale: Locale): NumberFormat = NumberFormat.getNumberInstance(locale).apply {
    minimumFractionDigits = 1
    maximumFractionDigits = 1
}

private const val TENTHS = 10f
