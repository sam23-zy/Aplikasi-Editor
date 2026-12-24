package com.frameflow.studio.feature.editor.text

import android.graphics.Typeface
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.data.fonts.UserFont
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.component.FfChip
import com.frameflow.studio.core.designsystem.component.FfConfirmDialog
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.text.BuiltinFont
import com.frameflow.studio.core.model.TextStyle
import com.frameflow.studio.feature.editor.ChipRow
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.SliderRow
import com.frameflow.studio.feature.editor.percentLabel
import com.frameflow.studio.feature.editor.rememberPending
import kotlin.math.roundToInt

/*
 * Choices of a text's look that titles and captions share. Each gives the whole new style to
 * onStyle; a slider gives it on release, having tried each value through onTry, when there is
 * one, as it moved.
 */

/**
 * The app's display fonts, then the phone's and the user's, each named in its own face from
 * [faces]; a long press on an imported one offers Delete. Then Bold, Italic and Import font, and a
 * note when [missingFont]. The display fonts' names are their own, in every language.
 */
@Composable
internal fun FontPicker(
    style: TextStyle,
    fonts: List<UserFont>,
    faces: Map<String, Typeface>,
    missingFont: Boolean,
    onStyle: (TextStyle) -> Unit,
    onImport: () -> Unit,
    onDelete: (String) -> Unit,
) {
    val families = remember(faces) { faces.mapValues { FontFamily(it.value) } }
    var deleting by remember { mutableStateOf<UserFont?>(null) }
    val deleteLabel = stringResource(R.string.editor_tool_delete)
    ChipRow {
        for (font in BuiltinFont.entries) {
            FfChip(
                text = font.displayName,
                selected = style.fontId == font.fontId,
                onClick = { onStyle(style.copy(fontId = font.fontId)) },
                fontFamily = families[font.fontId],
            )
        }
        for (name in TextStyle.SYSTEM_FONTS) {
            val id = "system:$name"
            FfChip(
                text = stringResource(systemFontLabel(name)),
                selected = style.fontId == id,
                onClick = { onStyle(style.copy(fontId = id)) },
                fontFamily = families[id],
            )
        }
        for (font in fonts) {
            val id = TextStyle.font(font.id)
            FfChip(
                text = font.name,
                selected = style.fontId == id,
                onClick = { onStyle(style.copy(fontId = id)) },
                fontFamily = families[id],
                onLongClick = { deleting = font },
                onLongClickLabel = deleteLabel,
            )
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.sm)) {
        FfChip(text = stringResource(R.string.editor_text_bold), selected = style.bold, onClick = { onStyle(style.copy(bold = !style.bold)) })
        FfChip(text = stringResource(R.string.editor_text_italic), selected = style.italic, onClick = { onStyle(style.copy(italic = !style.italic)) })
        Spacer(Modifier.weight(1f))
        FfButton(
            text = stringResource(R.string.editor_text_import_font),
            onClick = onImport,
            style = FfButtonStyle.Ghost,
            icon = FfIcons.Font,
            compact = true,
        )
    }
    if (missingFont) Note(stringResource(R.string.editor_text_font_missing))
    deleting?.let { font ->
        FfConfirmDialog(
            title = stringResource(R.string.editor_text_delete_font, font.name),
            message = stringResource(R.string.editor_text_delete_font_message),
            confirmLabel = deleteLabel,
            dismissLabel = stringResource(R.string.editor_cancel),
            onConfirm = {
                deleting = null
                onDelete(font.id)
            },
            onDismiss = { deleting = null },
            destructive = true,
        )
    }
}

/**
 * The outline: None, or a colour (an outline that was off gets [OUTLINE_WIDTH]), and its width.
 * [key] names the text, so a slider's value is its own.
 */
@Composable
internal fun OutlinePicker(key: String, style: TextStyle, onTry: ((TextStyle) -> Unit)?, onStyle: (TextStyle) -> Unit) {
    val on = style.outlineWidth > 0f && shows(style.outlineArgb)
    ColorSwatches(
        selectedArgb = style.outlineArgb.takeIf { on },
        onPick = { rgb ->
            onStyle(style.copy(outlineArgb = recoloured(style.outlineArgb, rgb), outlineWidth = if (on) style.outlineWidth else OUTLINE_WIDTH))
        },
        onNone = { onStyle(style.copy(outlineWidth = 0f)) },
    )
    if (on) {
        StyleSlider("$key:outline", R.string.editor_text_outline_width, style.outlineWidth, MIN_OUTLINE..MAX_OUTLINE, style, onTry, onStyle) {
            copy(outlineWidth = it)
        }
    }
}

/** The box behind the words: None, or a colour (opaque when it was off), its opacity and roundness. */
@Composable
internal fun BackgroundPicker(key: String, style: TextStyle, onTry: ((TextStyle) -> Unit)?, onStyle: (TextStyle) -> Unit) {
    val on = shows(style.backgroundArgb)
    ColorSwatches(
        selectedArgb = style.backgroundArgb.takeIf { on },
        onPick = { rgb -> onStyle(style.copy(backgroundArgb = recoloured(style.backgroundArgb, rgb))) },
        onNone = { onStyle(style.copy(backgroundArgb = 0)) },
    )
    if (on) {
        StyleSlider("$key:fill", R.string.editor_text_opacity, (style.backgroundArgb ushr 24) / 255f, MIN_BACKGROUND_ALPHA..1f, style, onTry, onStyle) {
            copy(backgroundArgb = ((it * 255).roundToInt().coerceIn(1, 255) shl 24) or (backgroundArgb and 0xFFFFFF))
        }
        StyleSlider("$key:roundness", R.string.editor_text_roundness, style.backgroundRadius, 0f..1f, style, onTry, onStyle) {
            copy(backgroundRadius = it)
        }
    }
}

/** A slider for one number of [style], shown as a percentage. */
@Composable
internal fun StyleSlider(
    key: String,
    @StringRes label: Int,
    committed: Float,
    range: ClosedFloatingPointRange<Float>,
    style: TextStyle,
    onTry: ((TextStyle) -> Unit)?,
    onStyle: (TextStyle) -> Unit,
    set: TextStyle.(Float) -> TextStyle,
) {
    TextSlider(
        key = key,
        label = stringResource(label),
        committed = committed,
        range = range,
        valueText = { percentLabel(it) },
        preview = onTry?.let { tryStyle -> { value: Float -> tryStyle(style.set(value)) } },
        commit = { onStyle(style.set(it)) },
    )
}

/** A labelled slider that tries its value through [preview] as it moves, when given, and sets it on release. */
@Composable
internal fun TextSlider(
    key: String,
    label: String,
    committed: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: @Composable (Float) -> String,
    preview: ((Float) -> Unit)?,
    commit: (Float) -> Unit,
) {
    var pending by rememberPending(key, committed)
    val value = (pending ?: committed).coerceIn(range)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            modifier = Modifier.width(LABEL_WIDTH),
            style = FrameflowTheme.typography.caption,
            color = FrameflowTheme.colors.textSecondary,
            maxLines = 2,
        )
        SliderRow(
            value = value,
            valueRange = range,
            onValueChange = {
                pending = it
                preview?.invoke(it)
            },
            onValueChangeFinished = { pending?.let(commit) },
            label = label,
            valueText = valueText(value),
        )
    }
}

/** A warning in a panel, such as a font that is gone. */
@Composable
internal fun Note(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.sm)) {
        FfIconImage(FfIcons.Warning, contentDescription = null, modifier = Modifier.size(20.dp), tint = FrameflowTheme.colors.textSecondary)
        Text(text = text, style = FrameflowTheme.typography.bodySmall, color = FrameflowTheme.colors.textSecondary)
    }
}

/** Whether a colour shows at all: its alpha is not zero. */
internal fun shows(argb: Int): Boolean = argb ushr 24 != 0

@StringRes
internal fun systemFontLabel(name: String): Int = when (name) {
    "medium" -> R.string.editor_font_medium
    "black" -> R.string.editor_font_black
    "condensed" -> R.string.editor_font_condensed
    "light" -> R.string.editor_font_light
    "serif" -> R.string.editor_font_serif
    "mono" -> R.string.editor_font_mono
    "casual" -> R.string.editor_font_casual
    "script" -> R.string.editor_font_script
    else -> R.string.editor_font_sans
}

/** The width a slider's label takes, so the sliders line up. */
internal val LABEL_WIDTH = 96.dp

/** A new outline's width, as captions have. */
private const val OUTLINE_WIDTH = 0.12f
private const val MIN_OUTLINE = 0.02f
private const val MAX_OUTLINE = 0.3f
private const val MIN_BACKGROUND_ALPHA = 0.1f
