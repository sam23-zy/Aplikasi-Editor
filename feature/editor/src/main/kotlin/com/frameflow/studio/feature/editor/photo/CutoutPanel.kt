package com.frameflow.studio.feature.editor.photo

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.component.FfChip
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.CutoutBackground
import com.frameflow.studio.feature.editor.CutoutUi
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.ToolPanel
import com.frameflow.studio.feature.editor.percentLabel
import com.frameflow.studio.feature.editor.text.SwatchDot
import com.frameflow.studio.feature.editor.text.TextSlider
import com.frameflow.studio.feature.editor.wholeLabel
import kotlin.math.roundToInt

/** The colours a cut-out's background can be, all opaque; white first. */
internal val CUTOUT_SWATCHES: List<Long> = listOf(
    0xFFFFFFFF,
    0xFF000000,
    0xFF808080,
    0xFFF3EBDD,
    0xFFBFD9F2,
    0xFFCDEBD9,
    0xFFF2CBD0,
    0xFFE3C99F,
)

/** Each of [CUTOUT_SWATCHES]' names for TalkBack, in the same order. */
private val CUTOUT_SWATCH_NAMES: List<Int> = listOf(
    R.string.editor_color_white,
    R.string.editor_color_black,
    R.string.editor_color_grey,
    R.string.editor_color_cream,
    R.string.editor_color_sky,
    R.string.editor_color_mint,
    R.string.editor_color_rose,
    R.string.editor_color_sand,
)

/**
 * The photo's cut-out. What shows behind the subject: None (see-through), Colour (the swatches,
 * white first), Blur (the photo itself blurred, by Amount) or Photo (another photo, picked in the
 * gallery through [onPickPhoto], so the chip changes nothing by itself). Then the subject's edge:
 * Feather softens it and Edge pulls it in or lets it out, each tried on the photo as it slides and
 * set on release. Find again looks for the subject anew; Remove cut-out puts the photo back as it
 * was.
 */
@Composable
internal fun CutoutPanel(
    cutout: CutoutUi,
    onBackground: (CutoutBackground) -> Unit,
    onPickPhoto: () -> Unit,
    onPreviewEdge: (feather: Float, edge: Float) -> Unit,
    onCommitEdge: (feather: Float, edge: Float) -> Unit,
    onPreviewBlur: (amount: Float) -> Unit,
    onFindAgain: () -> Unit,
    onRemove: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = FrameflowTheme.spacing
    val colors = FrameflowTheme.colors
    val saved = cutout.cutout
    val background = saved.background
    ToolPanel(title = stringResource(R.string.editor_tool_cut_out), onDone = onDone, modifier = modifier) {
        Text(
            text = stringResource(R.string.photo_cutout_background),
            style = FrameflowTheme.typography.caption,
            color = colors.textSecondary,
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            FfChip(
                text = stringResource(R.string.editor_text_none),
                selected = background == CutoutBackground.None,
                onClick = { onBackground(CutoutBackground.None) },
            )
            FfChip(
                text = stringResource(R.string.photo_cutout_colour),
                selected = background is CutoutBackground.Colour,
                onClick = { if (background !is CutoutBackground.Colour) onBackground(CutoutBackground.Colour(CUTOUT_SWATCHES.first())) },
            )
            FfChip(
                text = stringResource(R.string.photo_cutout_blur),
                selected = background is CutoutBackground.Blur,
                onClick = { if (background !is CutoutBackground.Blur) onBackground(CutoutBackground.Blur()) },
            )
            FfChip(
                text = stringResource(R.string.photo_cutout_photo),
                selected = background is CutoutBackground.Photo,
                onClick = onPickPhoto,
            )
        }
        when (background) {
            is CutoutBackground.Colour -> Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                CUTOUT_SWATCHES.forEachIndexed { index, argb ->
                    SwatchDot(argb = argb.toInt(), name = stringResource(CUTOUT_SWATCH_NAMES[index]), picked = background.argb == argb) {
                        onBackground(CutoutBackground.Colour(argb))
                    }
                }
            }
            is CutoutBackground.Blur -> TextSlider(
                key = "cutout_blur",
                label = stringResource(R.string.photo_cutout_amount),
                committed = background.amount,
                range = 0f..1f,
                valueText = { percentLabel(wholePercent(it)) },
                preview = onPreviewBlur,
                commit = { onBackground(CutoutBackground.Blur(wholePercent(it))) },
            )
            is CutoutBackground.Photo -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = cutout.backgroundName.orEmpty(),
                    modifier = Modifier.weight(1f),
                    style = FrameflowTheme.typography.body,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                FfButton(
                    text = stringResource(R.string.photo_cutout_change),
                    onClick = onPickPhoto,
                    style = FfButtonStyle.Ghost,
                    compact = true,
                )
            }
            CutoutBackground.None -> Unit
        }
        TextSlider(
            key = "cutout_feather",
            label = stringResource(R.string.photo_cutout_feather),
            committed = saved.feather,
            range = 0f..1f,
            valueText = { percentLabel(wholePercent(it)) },
            preview = { onPreviewEdge(it, saved.edge) },
            commit = { onCommitEdge(wholePercent(it), saved.edge) },
        )
        TextSlider(
            key = "cutout_edge",
            label = stringResource(R.string.photo_cutout_edge),
            committed = saved.edge,
            range = -1f..1f,
            valueText = { wholeLabel((it * PERCENT).roundToInt()) },
            preview = { onPreviewEdge(saved.feather, it) },
            commit = { onCommitEdge(saved.feather, wholePercent(it)) },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
            FfButton(
                text = stringResource(R.string.photo_cutout_find_again),
                onClick = onFindAgain,
                style = FfButtonStyle.Secondary,
                compact = true,
            )
            FfButton(
                text = stringResource(R.string.photo_cutout_remove),
                onClick = onRemove,
                style = FfButtonStyle.Ghost,
                compact = true,
            )
        }
    }
}

/** [share] to the nearest whole percent. */
private fun wholePercent(share: Float): Float = (share * PERCENT).roundToInt() / PERCENT

private const val PERCENT = 100f
