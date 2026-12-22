package com.frameflow.studio.feature.editor.color

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.component.FfSlider
import com.frameflow.studio.core.designsystem.icon.FfIcon
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.Adjustment
import com.frameflow.studio.core.model.Adjustments
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.ToneCurves
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.ToolPanel
import kotlin.math.roundToInt

private const val HSL = "HSL"
private const val CURVES = "CURVES"

/**
 * The twelve adjustments, HSL and Curves for [grade]. The chosen adjustment gets a slider;
 * moving it calls [onPreview] and letting go calls [onCommit] once. Reset returns the chosen
 * one to 0; Reset all clears every adjustment, HSL shift and curve, and leaves the look to the
 * Filters panel.
 */
@Composable
internal fun AdjustPanel(
    grade: ColorGrade,
    onPreview: (ColorGrade) -> Unit,
    onCommit: (ColorGrade) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var chosen by rememberSaveable { mutableStateOf(Adjustment.EXPOSURE.name) }
    // Moved but not yet in the project; dropped when the project's grade changes (the edit arriving, or an undo).
    var pending by remember(grade) { mutableStateOf<ColorGrade?>(null) }
    val shown = pending ?: grade
    val preview: (ColorGrade) -> Unit = {
        pending = it
        onPreview(it)
    }
    val commit: (ColorGrade) -> Unit = {
        pending = it
        onCommit(it)
    }
    val finish = { commit(pending ?: grade) }
    val cleared = shown.copy(adjustments = Adjustments(), hsl = emptyMap(), curves = ToneCurves())

    ToolPanel(
        title = stringResource(R.string.editor_tool_adjust),
        onDone = onClose,
        modifier = modifier,
        onReset = { commit(cleared) },
        canReset = cleared != shown,
        resetLabel = stringResource(R.string.editor_reset_all),
    ) {
        when (chosen) {
            HSL -> HslControls(shown, onPreview = preview, onFinished = finish, onCommit = commit)
            CURVES -> CurvesControls(shown, onPreview = preview, onCommit = commit)
            else -> {
                val adjustment = Adjustment.valueOf(chosen)
                val value = shown.adjustments[adjustment]
                AmountRow(
                    label = stringResource(adjustment.label),
                    value = value,
                    range = adjustment.min..adjustment.max,
                    onChange = { preview(shown.copy(adjustments = shown.adjustments.with(adjustment, it))) },
                    onFinished = finish,
                    onReset = { commit(shown.copy(adjustments = shown.adjustments.with(adjustment, 0f))) },
                )
            }
        }
        AdjustChoices(shown, chosen, onChoose = { chosen = it })
    }
}

/** A slider for one amount, with its value as the editor shows it (−100..+100, or 0..100 when it starts at 0). */
@Composable
internal fun AmountRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
    onReset: (() -> Unit)? = null,
    showLabel: Boolean = false,
) {
    val text = amountText(value, signed = range.start < 0f)
    Row(
        modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.sm),
    ) {
        if (showLabel) {
            Text(
                text = label,
                modifier = Modifier.widthIn(min = 80.dp, max = 96.dp),
                style = FrameflowTheme.typography.bodySmall,
                color = FrameflowTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        FfSlider(
            value = value,
            onValueChange = onChange,
            contentDescription = label,
            modifier = Modifier.weight(1f),
            valueText = text,
            valueRange = range,
            onValueChangeFinished = onFinished,
        )
        Text(
            text = text,
            modifier = Modifier.widthIn(min = 44.dp),
            style = FrameflowTheme.typography.numeric,
            color = FrameflowTheme.colors.textPrimary,
            textAlign = TextAlign.End,
            maxLines = 1,
        )
        if (onReset != null) {
            FfButton(
                text = stringResource(R.string.editor_reset),
                onClick = onReset,
                style = FfButtonStyle.Ghost,
                enabled = value != 0f,
                compact = true,
            )
        }
    }
}

/** [value] as the editor shows it: hundredths, signed for amounts that run both ways. */
internal fun amountText(value: Float, signed: Boolean): String {
    val n = (value * 100).roundToInt()
    return when {
        !signed || n == 0 -> "$n"
        n > 0 -> "+$n"
        else -> "\u2212${-n}"
    }
}

/** The twelve adjustments, then HSL and Curves, as a scrolling row; a dot marks the ones in use. */
@Composable
private fun AdjustChoices(grade: ColorGrade, chosen: String, onChoose: (String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
    ) {
        for (adjustment in Adjustment.entries) {
            Choice(
                icon = adjustment.icon,
                label = stringResource(adjustment.label),
                selected = chosen == adjustment.name,
                inUse = grade.adjustments[adjustment] != 0f,
                onClick = { onChoose(adjustment.name) },
            )
        }
        Choice(FfIcons.Hsl, stringResource(R.string.editor_adjust_hsl), chosen == HSL, inUse = grade.hsl.isNotEmpty()) { onChoose(HSL) }
        Choice(FfIcons.Curves, stringResource(R.string.editor_adjust_curves), chosen == CURVES, inUse = grade.curves != ToneCurves()) {
            onChoose(CURVES)
        }
    }
}

@Composable
private fun Choice(icon: FfIcon, label: String, selected: Boolean, inUse: Boolean, onClick: () -> Unit) {
    val colors = FrameflowTheme.colors
    val spacing = FrameflowTheme.spacing
    val tint = if (selected) colors.accentText else colors.textSecondary
    Column(
        modifier = Modifier
            .widthIn(min = 72.dp)
            .clip(FrameflowTheme.shapes.small)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = spacing.xs, vertical = spacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        FfIconImage(icon, contentDescription = null, modifier = Modifier.size(22.dp), tint = tint)
        Text(text = label, style = FrameflowTheme.typography.caption, color = tint, maxLines = 1)
        Box(
            Modifier
                .size(4.dp)
                .clip(CircleShape)
                .background(if (inUse) colors.accent else Color.Transparent),
        )
    }
}

private val Adjustment.icon: FfIcon
    get() = when (this) {
        Adjustment.EXPOSURE -> FfIcons.Exposure
        Adjustment.BRIGHTNESS -> FfIcons.Brightness
        Adjustment.CONTRAST -> FfIcons.Contrast
        Adjustment.HIGHLIGHTS -> FfIcons.Highlights
        Adjustment.SHADOWS -> FfIcons.Shadows
        Adjustment.WHITES -> FfIcons.Whites
        Adjustment.BLACKS -> FfIcons.Blacks
        Adjustment.SATURATION -> FfIcons.Saturation
        Adjustment.TEMPERATURE -> FfIcons.Temperature
        Adjustment.TINT -> FfIcons.Tint
        Adjustment.SHARPNESS -> FfIcons.Sharpness
        Adjustment.VIGNETTE -> FfIcons.Vignette
    }

@get:StringRes
internal val Adjustment.label: Int
    get() = when (this) {
        Adjustment.EXPOSURE -> R.string.editor_adjust_exposure
        Adjustment.BRIGHTNESS -> R.string.editor_adjust_brightness
        Adjustment.CONTRAST -> R.string.editor_adjust_contrast
        Adjustment.HIGHLIGHTS -> R.string.editor_adjust_highlights
        Adjustment.SHADOWS -> R.string.editor_adjust_shadows
        Adjustment.WHITES -> R.string.editor_adjust_whites
        Adjustment.BLACKS -> R.string.editor_adjust_blacks
        Adjustment.SATURATION -> R.string.editor_adjust_saturation
        Adjustment.TEMPERATURE -> R.string.editor_adjust_temperature
        Adjustment.TINT -> R.string.editor_adjust_tint
        Adjustment.SHARPNESS -> R.string.editor_adjust_sharpness
        Adjustment.VIGNETTE -> R.string.editor_adjust_vignette
    }
