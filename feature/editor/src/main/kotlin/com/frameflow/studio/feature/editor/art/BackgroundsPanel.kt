package com.frameflow.studio.feature.editor.art

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.art.Backdrop
import com.frameflow.studio.core.model.ArtSizes
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.ToolPanel

/**
 * Cards and the canvas colour. The twenty cards, the twelve colours then the eight gradients, at
 * the canvas's [aspect]: a tap puts one on the main track after the clip under the playhead. Below
 * them the colour behind clips that do not fill the frame: black, as a project starts, or one of
 * the twelve colours, with [canvasArgb], the project's, chosen.
 */
@Composable
internal fun BackgroundsPanel(
    aspect: AspectRatio,
    canvasArgb: Long,
    onCard: (Backdrop) -> Unit,
    onCanvas: (Long) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ToolPanel(title = stringResource(R.string.editor_tool_backgrounds), onDone = onDone, modifier = modifier) {
        val spacing = FrameflowTheme.spacing
        val colors = FrameflowTheme.colors
        val size = ArtSizes.forAspect(aspect)
        val (width, height) = if (size.width >= size.height) {
            CardLongSide to CardLongSide * (size.height.toFloat() / size.width)
        } else {
            CardLongSide * (size.width.toFloat() / size.height) to CardLongSide
        }
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            SectionLabel(stringResource(R.string.editor_backgrounds_cards))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (backdrop in Backdrop.entries) {
                    val label = stringResource(backdrop.label)
                    val shape = FrameflowTheme.shapes.small
                    Box(
                        Modifier
                            .size(width, height)
                            .testTag("card_${backdrop.id}")
                            .clip(shape)
                            .background(Brush.verticalGradient(listOf(Color(backdrop.topArgb), Color(backdrop.bottomArgb))))
                            .border(1.dp, colors.hairline, shape)
                            .clickable(role = Role.Button, onClick = { onCard(backdrop) })
                            .semantics { contentDescription = label },
                    )
                }
            }
            SectionLabel(stringResource(R.string.editor_backgrounds_canvas))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Swatch(
                    argb = BLACK.toInt(),
                    label = stringResource(R.string.editor_canvas_black),
                    tag = "canvas_black",
                    selected = canvasArgb == BLACK,
                    onClick = { onCanvas(BLACK) },
                )
                for (colour in SHAPE_COLOURS) {
                    val argb = colour.topArgb.toLong() and 0xFFFFFFFF
                    Swatch(
                        argb = colour.topArgb,
                        label = stringResource(colour.label),
                        tag = "canvas_${colour.id}",
                        selected = canvasArgb == argb,
                        onClick = { onCanvas(argb) },
                    )
                }
            }
            Text(
                text = stringResource(R.string.editor_backgrounds_canvas_note),
                style = FrameflowTheme.typography.caption,
                color = colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The name of a part of the panel, for a screen reader a heading. */
@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        modifier = Modifier.semantics { heading() },
        style = FrameflowTheme.typography.label,
        color = FrameflowTheme.colors.textSecondary,
    )
}

/** The canvas colour a project starts with. */
private const val BLACK = 0xFF000000

private val CardLongSide = 64.dp
