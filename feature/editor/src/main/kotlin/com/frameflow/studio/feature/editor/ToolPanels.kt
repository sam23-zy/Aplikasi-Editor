package com.frameflow.studio.feature.editor

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.component.FfChip
import com.frameflow.studio.core.designsystem.component.FfIconButton
import com.frameflow.studio.core.designsystem.component.FfSlider
import com.frameflow.studio.core.designsystem.icon.FfIcon
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.CanvasRules
import com.frameflow.studio.core.model.MAX_FADE_US
import com.frameflow.studio.core.model.MAX_SPEED
import com.frameflow.studio.core.model.MAX_VOLUME
import com.frameflow.studio.core.model.MIN_SPEED
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/*
 * The panels that take the tool row's place while a tool is open. A slider shows its value while
 * it moves and commits one edit when it is let go; presets, Mute and Reset commit at once.
 */

internal val SpeedPresets = listOf(0.25f, 0.5f, 1f, 1.5f, 2f, 4f)

private val RatioPresets = listOf(
    AspectRatio.Portrait9x16,
    AspectRatio.Landscape16x9,
    AspectRatio.Square,
    AspectRatio.Portrait4x5,
    AspectRatio.Cinema21x9,
)

/** Photo lengths the Duration slider covers; the trim handles reach further. */
private const val SHORTEST_PHOTO_US = 500_000L
private const val LONGEST_SLIDER_PHOTO_US = 30_000_000L

/**
 * The speed at [position] (0..1) of the speed slider, in steps of 0.05×. The scale is logarithmic,
 * so halving and doubling are the same distance and 1× sits in the middle.
 */
internal fun speedAt(position: Float): Float {
    val raw = MIN_SPEED * (MAX_SPEED / MIN_SPEED).pow(position.coerceIn(0f, 1f))
    return ((raw * 20).roundToInt() / 20f).coerceIn(MIN_SPEED, MAX_SPEED)
}

internal fun positionOfSpeed(speed: Float): Float =
    (ln(speed / MIN_SPEED) / ln(MAX_SPEED / MIN_SPEED)).coerceIn(0f, 1f)

/** The photo length at [position] (0..1) of the duration slider, logarithmic, in steps of 0.1 s. */
internal fun durationAt(position: Float): Long {
    val ratio = LONGEST_SLIDER_PHOTO_US.toDouble() / SHORTEST_PHOTO_US
    val raw = SHORTEST_PHOTO_US * ratio.pow(position.coerceIn(0f, 1f).toDouble())
    return ((raw / 100_000).roundToLong() * 100_000).coerceIn(SHORTEST_PHOTO_US, LONGEST_SLIDER_PHOTO_US)
}

internal fun positionOfDuration(us: Long): Float {
    val ratio = LONGEST_SLIDER_PHOTO_US.toDouble() / SHORTEST_PHOTO_US
    return (ln(us.coerceAtLeast(1).toDouble() / SHORTEST_PHOTO_US) / ln(ratio)).toFloat().coerceIn(0f, 1f)
}

/** The first clip's own proportions, for Ratio's Original; null while no clip knows its size. */
internal fun originalAspect(clips: List<ClipUi>): AspectRatio? = clips
    .firstOrNull { it.asset.isVisual && it.asset.displayWidth > 0 && it.asset.displayHeight > 0 }
    ?.let { CanvasRules.photoAspect(it.asset) }

@Composable
internal fun SpeedPanel(clip: ClipUi, onSpeed: (Float) -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val committed = clip.clip.speed
    var pending by rememberPending(clip.id, committed)
    val speed = pending ?: committed
    val title = stringResource(R.string.editor_tool_speed)
    ToolPanel(
        title = title,
        onDone = onDone,
        onReset = {
            pending = null
            onSpeed(1f)
        },
        canReset = speed != 1f,
        modifier = modifier,
    ) {
        SliderRow(
            value = positionOfSpeed(speed),
            onValueChange = { pending = speedAt(it) },
            onValueChangeFinished = { pending?.let(onSpeed) },
            label = title,
            valueText = speedLabel(speed),
        )
        ChipRow {
            for (preset in SpeedPresets) {
                FfChip(
                    text = speedLabel(preset),
                    selected = abs(speed - preset) < 0.001f,
                    onClick = {
                        pending = null
                        onSpeed(preset)
                    },
                )
            }
        }
        Text(
            text = stringResource(R.string.editor_length, lengthLabel(clip.clip.copy(speed = speed).durationUs)),
            style = FrameflowTheme.typography.bodySmall,
            color = FrameflowTheme.colors.textSecondary,
        )
    }
}

@Composable
internal fun VolumePanel(
    clip: ClipUi,
    onVolume: (Float) -> Unit,
    onFades: (fadeInUs: Long, fadeOutUs: Long) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val committed = clip.clip.volume
    var pending by rememberPending(clip.id, committed)
    val volume = pending ?: committed
    val title = stringResource(R.string.editor_tool_volume)
    val muted = volume == 0f
    // Each fade can last up to the clip's length (and 10 s); the model shares the length between both.
    val longestFadeUs = minOf(MAX_FADE_US, clip.durationUs)
    ToolPanel(
        title = title,
        onDone = onDone,
        onReset = {
            pending = null
            onVolume(1f)
        },
        canReset = volume != 1f,
        modifier = modifier,
    ) {
        SliderRow(
            value = volume,
            valueRange = 0f..MAX_VOLUME,
            onValueChange = { pending = (it * 100).roundToInt() / 100f },
            onValueChangeFinished = { pending?.let(onVolume) },
            label = title,
            valueText = volumeLabel(volume),
        )
        FfButton(
            text = stringResource(if (muted) R.string.editor_unmute else R.string.editor_mute),
            onClick = {
                pending = null
                onVolume(if (muted) 1f else 0f)
            },
            style = FfButtonStyle.Secondary,
            icon = if (muted) FfIcons.VolumeOn else FfIcons.VolumeOff,
            compact = true,
        )
        FadeRow(
            key = "${clip.id}:in",
            label = stringResource(R.string.editor_fade_in),
            committedUs = clip.clip.fadeInUs,
            longestUs = longestFadeUs,
            onCommit = { onFades(it, clip.clip.fadeOutUs) },
        )
        FadeRow(
            key = "${clip.id}:out",
            label = stringResource(R.string.editor_fade_out),
            committedUs = clip.clip.fadeOutUs,
            longestUs = longestFadeUs,
            onCommit = { onFades(clip.clip.fadeInUs, it) },
        )
    }
}

/** A fade's length on a slider of tenths of a second, set on release. */
@Composable
private fun FadeRow(key: String, label: String, committedUs: Long, longestUs: Long, onCommit: (Long) -> Unit) {
    var pending by rememberPending(key, committedUs)
    val fadeUs = (pending ?: committedUs).coerceIn(0, longestUs)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            modifier = Modifier.width(96.dp),
            style = FrameflowTheme.typography.caption,
            color = FrameflowTheme.colors.textSecondary,
            maxLines = 2,
        )
        SliderRow(
            value = fadeUs / 1_000_000f,
            valueRange = 0f..longestUs / 1_000_000f,
            onValueChange = { seconds -> pending = (seconds * 10).roundToLong() * 100_000 },
            onValueChangeFinished = { pending?.let(onCommit) },
            label = label,
            valueText = lengthLabel(fadeUs),
        )
    }
}

/** How long a photo is shown; Reset goes back to the length set in Settings. */
@Composable
internal fun DurationPanel(
    clip: ClipUi,
    defaultUs: Long,
    onDuration: (Long) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val committed = clip.durationUs
    var pending by rememberPending(clip.id, committed)
    val duration = pending ?: committed
    val title = stringResource(R.string.editor_tool_duration)
    ToolPanel(
        title = title,
        onDone = onDone,
        onReset = {
            pending = null
            onDuration(defaultUs)
        },
        canReset = duration != defaultUs,
        modifier = modifier,
    ) {
        SliderRow(
            value = positionOfDuration(duration),
            onValueChange = { pending = durationAt(it) },
            onValueChangeFinished = { pending?.let(onDuration) },
            label = title,
            valueText = lengthLabel(duration),
        )
    }
}

/** The project's shape: the first clip's own (Original) or a common one. */
@Composable
internal fun RatioPanel(
    current: AspectRatio,
    original: AspectRatio?,
    onRatio: (AspectRatio) -> Unit,
    /** Makes every main clip fill the chosen frame, following the faces in it. */
    onSmartCrop: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ToolPanel(title = stringResource(R.string.editor_tool_ratio), onDone = onDone, modifier = modifier) {
        ChipRow {
            if (original != null) {
                FfChip(
                    text = stringResource(R.string.editor_ratio_original),
                    selected = current == original,
                    onClick = { onRatio(original) },
                )
            }
            for (ratio in RatioPresets) {
                FfChip(text = ratio.toString(), selected = current == ratio, onClick = { onRatio(ratio) })
            }
        }
        FfButton(
            text = stringResource(R.string.editor_smart_crop),
            onClick = onSmartCrop,
            modifier = Modifier.padding(top = FrameflowTheme.spacing.sm),
            style = FfButtonStyle.Secondary,
            icon = FfIcons.SmartCrop,
            compact = true,
        )
    }
}

/** Title, Reset ([resetLabel] when it resets more) and Done above the panel's controls. */
@Composable
internal fun ToolPanel(
    title: String,
    /** Closes the panel; null hides Done, for a panel that must be finished another way. */
    onDone: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onReset: (() -> Unit)? = null,
    canReset: Boolean = false,
    resetLabel: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val spacing = FrameflowTheme.spacing
    Column(
        modifier
            .fillMaxWidth()
            .padding(start = spacing.screen, end = spacing.xs, bottom = spacing.md),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
                style = FrameflowTheme.typography.bodyStrong,
                color = FrameflowTheme.colors.textPrimary,
            )
            if (onReset != null) {
                FfButton(
                    text = resetLabel ?: stringResource(R.string.editor_reset),
                    onClick = onReset,
                    style = FfButtonStyle.Ghost,
                    enabled = canReset,
                    compact = true,
                )
            }
            if (onDone != null) {
                FfIconButton(
                    icon = FfIcons.Check,
                    contentDescription = stringResource(R.string.editor_done),
                    onClick = onDone,
                    tint = FrameflowTheme.colors.textPrimary,
                )
            }
        }
        Column(
            modifier = Modifier.padding(end = spacing.screen - spacing.xs),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
            content = content,
        )
    }
}

@Composable
internal fun SliderRow(
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    label: String,
    valueText: String,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    enabled: Boolean = true,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.md)) {
        FfSlider(
            value = value,
            onValueChange = onValueChange,
            contentDescription = label,
            modifier = Modifier.weight(1f),
            valueText = valueText,
            valueRange = valueRange,
            onValueChangeFinished = onValueChangeFinished,
            enabled = enabled,
        )
        Text(
            text = valueText,
            modifier = Modifier.widthIn(min = 56.dp),
            style = FrameflowTheme.typography.numeric,
            color = if (enabled) FrameflowTheme.colors.textPrimary else FrameflowTheme.colors.textTertiary,
            textAlign = TextAlign.End,
            maxLines = 1,
        )
    }
}

/** The name of a group of controls or rows in a panel, read as a heading. */
@Composable
internal fun GroupHeading(text: String) {
    Text(
        text = text,
        modifier = Modifier
            .padding(top = FrameflowTheme.spacing.xs)
            .semantics { heading() },
        style = FrameflowTheme.typography.caption,
        color = FrameflowTheme.colors.textTertiary,
    )
}

@Composable
internal fun ChipRow(content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.sm),
    ) { content() }
}

/** A line of text that turns a setting on and off, the whole line being the switch; [icon] leads it. */
@Composable
internal fun SwitchRow(text: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, icon: FfIcon? = null) {
    val colors = FrameflowTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(FrameflowTheme.shapes.small)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = FrameflowTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) FfIconImage(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = colors.textSecondary)
        Text(
            text = text,
            modifier = Modifier
                .weight(1f)
                .padding(start = if (icon != null) FrameflowTheme.spacing.sm else 0.dp, end = FrameflowTheme.spacing.sm),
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

/**
 * A value moved on a slider but not yet in the project. It is dropped whenever the project's value
 * changes, which is the edit arriving or an undo replacing it.
 */
@Composable
internal fun <T : Any> rememberPending(key: String, committed: T): MutableState<T?> {
    val pending = remember(key) { mutableStateOf<T?>(null) }
    LaunchedEffect(key, committed) { pending.value = null }
    return pending
}
