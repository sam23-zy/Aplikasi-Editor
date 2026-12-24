package com.frameflow.studio.feature.editor.photo

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.frameflow.studio.core.model.PhotoBorder
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.SwitchRow
import com.frameflow.studio.feature.editor.ToolPanel
import com.frameflow.studio.feature.editor.percentLabel
import com.frameflow.studio.feature.editor.text.ColorSwatches
import com.frameflow.studio.feature.editor.text.TextSlider
import kotlin.math.roundToInt

/**
 * The photo's border. The switch puts on [PhotoBorder]'s white band or takes it away. With a
 * border: its Width, 0–20% of the photo's shorter side in whole percent, tried on the photo
 * through [onPreview] as it slides and given to [onBorder] on release; and the text panel's
 * colours, each an opaque band of the same width. Reset puts the white band back.
 */
@Composable
internal fun BorderPanel(
    border: PhotoBorder?,
    onBorder: (PhotoBorder?) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    onPreview: (PhotoBorder) -> Unit = {},
) {
    ToolPanel(
        title = stringResource(R.string.photo_tool_border),
        onDone = onDone,
        onReset = { onBorder(PhotoBorder()) },
        canReset = border != null && border != PhotoBorder(),
        modifier = modifier,
    ) {
        SwitchRow(
            text = stringResource(R.string.photo_border_on),
            checked = border != null,
            onCheckedChange = { on -> onBorder(if (on) PhotoBorder() else null) },
        )
        if (border != null) {
            TextSlider(
                key = "border_width",
                label = stringResource(R.string.photo_border_width),
                committed = border.width,
                range = 0f..PhotoBorder.MAX_WIDTH,
                valueText = { percentLabel(wholePercent(it)) },
                preview = { onPreview(border.copy(width = it)) },
                commit = { onBorder(border.copy(width = wholePercent(it))) },
            )
            ColorSwatches(
                selectedArgb = border.colorArgb,
                onPick = { rgb -> onBorder(border.copy(colorArgb = OPAQUE or rgb)) },
            )
        }
    }
}

/** [share] to the nearest whole percent. */
private fun wholePercent(share: Float): Float = (share * PERCENT).roundToInt() / PERCENT

private const val PERCENT = 100f
private const val OPAQUE = 0xFF shl 24
