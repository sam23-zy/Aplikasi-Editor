package com.frameflow.studio.feature.editor.overlay

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.SliderRow
import com.frameflow.studio.feature.editor.ToolPanel
import com.frameflow.studio.feature.editor.percentLabel
import com.frameflow.studio.feature.editor.rememberPending
import kotlin.math.roundToInt

/**
 * An overlay's opacity at the playhead, in whole percent: the slider shows the value as it moves
 * and [onCommit] gets it, as a share, on release. Reset makes it opaque again.
 */
@Composable
internal fun OpacityPanel(
    clipId: String,
    opacityPercent: Int,
    onCommit: (Float) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var pending by rememberPending(clipId, opacityPercent)
    val percent = pending ?: opacityPercent
    val title = stringResource(R.string.editor_tool_opacity)
    ToolPanel(
        title = title,
        onDone = onDone,
        onReset = {
            pending = null
            onCommit(1f)
        },
        canReset = percent != FULL,
        modifier = modifier,
    ) {
        SliderRow(
            value = percent.toFloat(),
            valueRange = 0f..FULL.toFloat(),
            onValueChange = { pending = it.roundToInt() },
            onValueChangeFinished = { pending?.let { onCommit(it / FULL.toFloat()) } },
            label = title,
            valueText = percentLabel(percent / FULL.toFloat()),
        )
    }
}

private const val FULL = 100
