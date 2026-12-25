package com.frameflow.studio.feature.editor.text

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.component.FfChip
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.feature.editor.R

/** A colour on offer for text, by its RGB and its name for TalkBack. */
internal enum class Swatch(val rgb: Int, @StringRes val label: Int) {
    WHITE(0xFFFFFF, R.string.editor_color_white),
    LIGHT_GREY(0xBDBDBD, R.string.editor_color_light_grey),
    GREY(0x757575, R.string.editor_color_grey),
    BLACK(0x000000, R.string.editor_color_black),
    RED(0xE53935, R.string.editor_color_red),
    PINK(0xEC407A, R.string.editor_color_pink),
    PURPLE(0x8E24AA, R.string.editor_color_purple),
    INDIGO(0x3949AB, R.string.editor_color_indigo),
    BLUE(0x1E88E5, R.string.editor_color_blue),
    SKY(0x4FC3F7, R.string.editor_color_sky),
    CYAN(0x00ACC1, R.string.editor_color_cyan),
    TEAL(0x00897B, R.string.editor_color_teal),
    GREEN(0x43A047, R.string.editor_color_green),
    LIME(0xC0CA33, R.string.editor_color_lime),
    YELLOW(0xFDD835, R.string.editor_color_yellow),
    AMBER(0xFFB300, R.string.editor_color_amber),
    ORANGE(0xFB8C00, R.string.editor_color_orange),
    CORAL(0xFF7043, R.string.editor_color_coral),
    BROWN(0x6D4C41, R.string.editor_color_brown),
    CREAM(0xFFF3C4, R.string.editor_color_cream),
}

/** [argb] with its colour from [rgb] and its own opacity, or [alphaWhenOff] when it had none. */
internal fun recoloured(argb: Int, rgb: Int, alphaWhenOff: Int = 0xFF): Int {
    val alpha = (argb ushr 24).takeIf { it != 0 } ?: alphaWhenOff
    return (alpha shl 24) or (rgb and 0xFFFFFF)
}

/**
 * The swatches in a row that scrolls sideways, the one matching [selectedArgb]'s colour picked
 * (none when it is null); with [onNone], a None chip first, picked when [selectedArgb] is null.
 */
@Composable
internal fun ColorSwatches(
    selectedArgb: Int?,
    onPick: (rgb: Int) -> Unit,
    modifier: Modifier = Modifier,
    onNone: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onNone != null) {
            FfChip(text = stringResource(R.string.editor_text_none), selected = selectedArgb == null, onClick = onNone)
        }
        for (swatch in Swatch.entries) {
            val picked = selectedArgb != null && selectedArgb and 0xFFFFFF == swatch.rgb
            SwatchDot(argb = 0xFF000000.toInt() or swatch.rgb, name = stringResource(swatch.label), picked = picked) { onPick(swatch.rgb) }
        }
    }
}

/** One colour to pick, [argb], as a dot ringed while [picked]; [name] says which for TalkBack. */
@Composable
internal fun SwatchDot(argb: Int, name: String, picked: Boolean, onPick: () -> Unit) {
    val colors = FrameflowTheme.colors
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .selectable(selected = picked, role = Role.RadioButton, onClick = onPick)
            .semantics { contentDescription = name }
            .border(2.dp, if (picked) colors.textPrimary else Color.Transparent, CircleShape)
            .padding(4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(Color(argb))
                // A hairline keeps black on the dark panel, and white on light, in sight.
                .border(1.dp, colors.hairline, CircleShape),
        )
    }
}
