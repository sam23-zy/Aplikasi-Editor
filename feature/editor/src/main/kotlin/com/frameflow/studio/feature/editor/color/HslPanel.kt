package com.frameflow.studio.feature.editor.color

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.HslBand
import com.frameflow.studio.core.model.HslShift
import com.frameflow.studio.feature.editor.R

/**
 * The eight colour bands as swatches, and hue, saturation and luminance sliders for the chosen
 * one. Sliders call [onPreview] while moving and [onFinished] when let go; Reset sets the band
 * back through [onCommit].
 */
@Composable
internal fun HslControls(
    grade: ColorGrade,
    onPreview: (ColorGrade) -> Unit,
    onFinished: () -> Unit,
    onCommit: (ColorGrade) -> Unit,
) {
    var band by rememberSaveable { mutableStateOf(HslBand.RED) }
    val shift = grade.hsl[band] ?: HslShift()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(horizontalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.sm)) {
            for (each in HslBand.entries) {
                Swatch(each, selected = each == band, inUse = grade.hsl.containsKey(each)) { band = each }
            }
        }
        Spacer(Modifier.weight(1f))
        FfButton(
            text = stringResource(R.string.editor_reset),
            onClick = { onCommit(grade.withHsl(band, HslShift())) },
            style = FfButtonStyle.Ghost,
            enabled = !shift.isIdentity,
            compact = true,
        )
    }
    AmountRow(
        label = stringResource(R.string.editor_hsl_hue),
        value = shift.hue,
        range = -1f..1f,
        onChange = { onPreview(grade.withHsl(band, shift.copy(hue = it))) },
        onFinished = onFinished,
        showLabel = true,
    )
    AmountRow(
        label = stringResource(R.string.editor_adjust_saturation),
        value = shift.saturation,
        range = -1f..1f,
        onChange = { onPreview(grade.withHsl(band, shift.copy(saturation = it))) },
        onFinished = onFinished,
        showLabel = true,
    )
    AmountRow(
        label = stringResource(R.string.editor_hsl_luminance),
        value = shift.luminance,
        range = -1f..1f,
        onChange = { onPreview(grade.withHsl(band, shift.copy(luminance = it))) },
        onFinished = onFinished,
        showLabel = true,
    )
}

@Composable
private fun Swatch(band: HslBand, selected: Boolean, inUse: Boolean, onClick: () -> Unit) {
    val colors = FrameflowTheme.colors
    val name = stringResource(band.label)
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .border(if (selected) 2.dp else 0.dp, if (selected) colors.textPrimary else Color.Transparent, CircleShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(if (selected) 18.dp else 22.dp)
                .clip(CircleShape)
                .background(band.swatch),
        )
        if (inUse) {
            Box(
                Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(colors.textPrimary),
            )
        }
    }
}

/** The band's own colour: the data shown, not a theme colour. */
internal val HslBand.swatch: Color get() = Color.hsl(centerDegrees, 0.75f, 0.55f)

@get:StringRes
internal val HslBand.label: Int
    get() = when (this) {
        HslBand.RED -> R.string.editor_hsl_red
        HslBand.ORANGE -> R.string.editor_hsl_orange
        HslBand.YELLOW -> R.string.editor_hsl_yellow
        HslBand.GREEN -> R.string.editor_hsl_green
        HslBand.AQUA -> R.string.editor_hsl_aqua
        HslBand.BLUE -> R.string.editor_hsl_blue
        HslBand.PURPLE -> R.string.editor_hsl_purple
        HslBand.MAGENTA -> R.string.editor_hsl_magenta
    }
