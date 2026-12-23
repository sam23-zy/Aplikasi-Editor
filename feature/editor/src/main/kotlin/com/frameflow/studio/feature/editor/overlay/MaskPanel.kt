package com.frameflow.studio.feature.editor.overlay

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.frameflow.studio.core.designsystem.component.FfChip
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.LayerMask
import com.frameflow.studio.core.model.MaskShape
import com.frameflow.studio.feature.editor.ChipRow
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.SwitchRow
import com.frameflow.studio.feature.editor.ToolPanel

/**
 * An overlay's mask. The chips choose its shape, or None to take it away; a new shape starts from
 * its defaults where the mask's centre was. The controls are the shape's own: Width and Height for
 * a circle or a rectangle, Band (its height) for a mirror; then Feather, Roundness for a rectangle,
 * Rotation and Invert. Each is given to [onMask] on release. The centre is dragged on the stage.
 * Reset puts the shape's defaults back.
 */
@Composable
internal fun MaskPanel(
    mask: LayerMask?,
    onMask: (LayerMask?) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ToolPanel(
        title = stringResource(R.string.editor_tool_mask),
        onDone = onDone,
        onReset = { mask?.let { onMask(LayerMask(it.shape)) } },
        canReset = mask != null && mask != LayerMask(mask.shape),
        modifier = modifier,
    ) {
        ChipRow {
            FfChip(text = stringResource(R.string.editor_mask_none), selected = mask == null, onClick = { if (mask != null) onMask(null) })
            for (shape in MaskShape.entries) {
                FfChip(
                    text = stringResource(shape.label),
                    selected = mask?.shape == shape,
                    onClick = {
                        if (mask?.shape != shape) {
                            onMask(LayerMask(shape, centerX = mask?.centerX ?: CENTRE, centerY = mask?.centerY ?: CENTRE))
                        }
                    },
                )
            }
        }
        if (mask != null) {
            Column(
                Modifier
                    .padding(top = FrameflowTheme.spacing.sm)
                    .heightIn(max = PANEL_MAX_HEIGHT)
                    .verticalScroll(rememberScrollState()),
            ) {
                when (mask.shape) {
                    MaskShape.CIRCLE, MaskShape.RECTANGLE -> {
                        PercentSlider(stringResource(R.string.editor_mask_width), mask.width, SIZES) { onMask(mask.copy(width = it)) }
                        PercentSlider(stringResource(R.string.editor_mask_height), mask.height, SIZES) { onMask(mask.copy(height = it)) }
                    }
                    MaskShape.MIRROR -> PercentSlider(stringResource(R.string.editor_mask_band), mask.height, SIZES) { onMask(mask.copy(height = it)) }
                    MaskShape.LINEAR -> Unit
                }
                PercentSlider(stringResource(R.string.editor_mask_feather), mask.feather) { onMask(mask.copy(feather = it)) }
                if (mask.shape == MaskShape.RECTANGLE) {
                    PercentSlider(stringResource(R.string.editor_mask_roundness), mask.roundness) { onMask(mask.copy(roundness = it)) }
                }
                DegreesSlider(stringResource(R.string.editor_mask_rotation), mask.rotationDegrees) { onMask(mask.copy(rotationDegrees = it)) }
                SwitchRow(
                    text = stringResource(R.string.editor_mask_invert),
                    checked = mask.invert,
                    onCheckedChange = { onMask(mask.copy(invert = it)) },
                )
            }
        }
    }
}

@get:StringRes
private val MaskShape.label: Int
    get() = when (this) {
        MaskShape.LINEAR -> R.string.editor_mask_linear
        MaskShape.MIRROR -> R.string.editor_mask_mirror
        MaskShape.CIRCLE -> R.string.editor_mask_circle
        MaskShape.RECTANGLE -> R.string.editor_mask_rectangle
    }

/** A shape's sizes, as shares of the picture's width or height. */
private val SIZES = LayerMask.MIN_SIZE..LayerMask.MAX_SIZE

private const val CENTRE = 0.5f
