package com.frameflow.studio.feature.editor.overlay

import androidx.compose.runtime.Composable
import com.frameflow.studio.feature.editor.degreesLabel
import com.frameflow.studio.feature.editor.percentLabel
import com.frameflow.studio.feature.editor.text.TextSlider
import kotlin.math.roundToInt

/**
 * A share on a labelled slider in whole percent, reaching the shares in [range]. It shows the value
 * as it moves and gives [onCommit] the share on release. A drag in progress is kept while [key] stays.
 */
@Composable
internal fun PercentSlider(
    label: String,
    share: Float,
    range: ClosedFloatingPointRange<Float> = 0f..1f,
    key: String = label,
    onCommit: (Float) -> Unit,
) =
    TextSlider(
        key = key,
        label = label,
        committed = share * WHOLE,
        range = range.start * WHOLE..range.endInclusive * WHOLE,
        valueText = { percentLabel(it.roundToInt() / WHOLE) },
        preview = null,
        commit = { onCommit((it.roundToInt() / WHOLE).coerceIn(range)) },
    )

/** A clockwise turn on a labelled slider in whole degrees, from −180 to 180, given to [onCommit] on release. */
@Composable
internal fun DegreesSlider(label: String, degrees: Float, onCommit: (Float) -> Unit) =
    TextSlider(
        key = label,
        label = label,
        committed = degrees,
        range = -HALF_TURN..HALF_TURN,
        valueText = { degreesLabel(it.roundToInt()) },
        preview = null,
        commit = { onCommit(it.roundToInt().toFloat()) },
    )

private const val WHOLE = 100f
private const val HALF_TURN = 180f
