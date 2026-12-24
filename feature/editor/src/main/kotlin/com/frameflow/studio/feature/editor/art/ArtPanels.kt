package com.frameflow.studio.feature.editor.art

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.component.FfChip
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.art.ArtPainter
import com.frameflow.studio.core.media.art.FrameArt
import com.frameflow.studio.core.media.art.StickerArt
import com.frameflow.studio.core.model.ArtSizes
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.OwnedMedia
import com.frameflow.studio.core.model.ShapeKind
import com.frameflow.studio.core.model.ShapeSpec
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.ShapeChoice
import com.frameflow.studio.feature.editor.ToolPanel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The thirty stickers, two rows that scroll sideways; a tap adds one at the playhead. */
@Composable
internal fun StickersPanel(onAdd: (StickerArt) -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier) {
    ToolPanel(title = stringResource(R.string.editor_tool_stickers), onDone = onDone, modifier = modifier) {
        val spacing = FrameflowTheme.spacing
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .testTag("stickers_grid"),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            for (column in StickerArt.entries.chunked(GRID_ROWS)) {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    for (sticker in column) {
                        ArtTile(
                            uri = sticker.uri,
                            label = stringResource(sticker.label),
                            tag = "sticker_${sticker.id}",
                            width = TileSize,
                            height = TileSize,
                            onClick = { onAdd(sticker) },
                        )
                    }
                }
            }
        }
    }
}

/**
 * The eight shapes drawn in [choice], the twelve colours they can be and Filled or Outline; a tap
 * on a shape adds it at the playhead.
 */
@Composable
internal fun ShapesPanel(
    choice: ShapeChoice,
    onAdd: (ShapeKind) -> Unit,
    onColor: (Int) -> Unit,
    onFilled: (Boolean) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ToolPanel(title = stringResource(R.string.editor_tool_shapes), onDone = onDone, modifier = modifier) {
        val spacing = FrameflowTheme.spacing
        Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                for (kind in ShapeKind.entries) {
                    ArtTile(
                        uri = OwnedMedia.shapeUri(ShapeSpec(kind, choice.argb, choice.filled)),
                        label = stringResource(kind.label),
                        tag = "shape_${kind.name}",
                        width = TileSize,
                        height = TileSize,
                        onClick = { onAdd(kind) },
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (colour in SHAPE_COLOURS) {
                    Swatch(
                        argb = colour.topArgb,
                        label = stringResource(colour.label),
                        tag = "swatch_${colour.id}",
                        selected = colour.topArgb == choice.argb,
                        onClick = { onColor(colour.topArgb) },
                    )
                }
            }
            Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                FfChip(text = stringResource(R.string.editor_shape_filled), selected = choice.filled, onClick = { onFilled(true) })
                FfChip(text = stringResource(R.string.editor_shape_outline), selected = !choice.filled, onClick = { onFilled(false) })
            }
        }
    }
}

/**
 * The six frames, each shown at the canvas's [aspect] as it will be added; a tap adds one over the
 * whole picture from the playhead to the end.
 */
@Composable
internal fun FramesPanel(aspect: AspectRatio, onAdd: (FrameArt) -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier) {
    ToolPanel(title = stringResource(R.string.editor_tool_frames), onDone = onDone, modifier = modifier) {
        val size = ArtSizes.forAspect(aspect)
        val (width, height) = if (size.width >= size.height) {
            FrameLongSide to FrameLongSide * (size.height.toFloat() / size.width)
        } else {
            FrameLongSide * (size.width.toFloat() / size.height) to FrameLongSide
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (frame in FrameArt.entries) {
                ArtTile(
                    uri = OwnedMedia.frameUri(frame.id, size.width, size.height),
                    label = stringResource(frame.label),
                    tag = "frame_${frame.id}",
                    width = width,
                    height = height,
                    inset = 0.dp,
                    onClick = { onAdd(frame) },
                )
            }
        }
    }
}

/**
 * The picture [uri] names, drawn small off the main thread, on a grey like a dim picture so light
 * and dark art both show; a button read out as [label].
 */
@Composable
private fun ArtTile(uri: String, label: String, tag: String, width: Dp, height: Dp, onClick: () -> Unit, inset: Dp = 6.dp) {
    val shape = FrameflowTheme.shapes.small
    val px = with(LocalDensity.current) { maxOf(width, height).roundToPx() }
    val picture by produceState<ImageBitmap?>(initialValue = null, uri, px) {
        value = withContext(Dispatchers.Default) { ArtPainter.preview(uri, px)?.asImageBitmap() }
    }
    Box(
        modifier = Modifier
            .size(width, height)
            .testTag(tag)
            .clip(shape)
            .background(Stage)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        picture?.let {
            Image(
                bitmap = it,
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(inset),
                contentScale = ContentScale.Fit,
            )
        }
    }
}

/** One of the shape colours, read out as [label]; the chosen one has an accent ring. */
@Composable
private fun Swatch(argb: Int, label: String, tag: String, selected: Boolean, onClick: () -> Unit) {
    val colors = FrameflowTheme.colors
    Box(
        modifier = Modifier
            .size(SwatchSize)
            .testTag(tag)
            .clip(CircleShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label }
            .border(2.dp, if (selected) colors.accent else Color.Transparent, CircleShape)
            .padding(4.dp)
            .clip(CircleShape)
            .background(Color(argb))
            .border(1.dp, colors.hairline, CircleShape),
    )
}

/** The tiles come in two rows that scroll sideways together. */
private const val GRID_ROWS = 2

private val TileSize = 56.dp
private val FrameLongSide = 72.dp
private val SwatchSize = 36.dp

/** A dim grey picture to show art on, light at the top and dark at the bottom. */
private val Stage = Brush.verticalGradient(listOf(Color(0xFF8E8E96), Color(0xFF2E2E33)))
