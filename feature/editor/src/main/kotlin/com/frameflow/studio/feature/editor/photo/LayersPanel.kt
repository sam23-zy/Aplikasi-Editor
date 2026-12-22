package com.frameflow.studio.feature.editor.photo

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.component.FfSlider
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.thumbnail.ThumbnailRequest
import com.frameflow.studio.core.model.ImageLayer
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.feature.editor.LayerUi
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.ToolButton
import com.frameflow.studio.feature.editor.ToolPanel
import com.frameflow.studio.feature.editor.percentLabel

/**
 * The photo's layers, top first, each with its picture and opacity, and what can be done with
 * the picked one: bring it forward, send it back or delete it. Add image asks the gallery for
 * more. [layers] come bottom first, as the project keeps them. An opacity drag is shown through
 * [onPreview] and becomes one edit on release.
 */
@Composable
internal fun LayersPanel(
    layers: List<LayerUi>,
    selectedId: String?,
    onSelect: (String?) -> Unit,
    onUpdate: (ImageLayer) -> Unit,
    onMove: (layerId: String, toIndex: Int) -> Unit,
    onRemove: (layerId: String) -> Unit,
    onAdd: () -> Unit,
    onRelink: (assetId: String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    onPreview: (ImageLayer) -> Unit = {},
) {
    val spacing = FrameflowTheme.spacing
    val colors = FrameflowTheme.colors
    val index = layers.indexOfFirst { it.id == selectedId }
    val picked = layers.getOrNull(index)
    val full = layers.size >= ImageLayer.MAX_LAYERS

    ToolPanel(title = stringResource(R.string.editor_tool_layers), onDone = onClose, modifier = modifier) {
        if (layers.isEmpty()) {
            Text(
                text = stringResource(R.string.editor_layers_empty),
                style = FrameflowTheme.typography.body,
                color = colors.textSecondary,
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = LIST_MAX_HEIGHT),
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                items(layers.asReversed(), key = { it.id }) { layer ->
                    LayerRow(
                        layer = layer,
                        selected = layer.id == selectedId,
                        onSelect = { onSelect(layer.id) },
                        onPreview = onPreview,
                        onUpdate = onUpdate,
                        onRelink = { onRelink(layer.asset.id) },
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            ToolButton(
                icon = FfIcons.BringForward,
                label = stringResource(R.string.editor_layer_forward),
                onClick = { picked?.let { onMove(it.id, index + 1) } },
                enabled = picked != null && index < layers.lastIndex,
            )
            ToolButton(
                icon = FfIcons.SendBackward,
                label = stringResource(R.string.editor_layer_backward),
                onClick = { picked?.let { onMove(it.id, index - 1) } },
                enabled = picked != null && index > 0,
            )
            ToolButton(
                icon = FfIcons.Delete,
                label = stringResource(R.string.editor_tool_delete),
                onClick = { picked?.let { onRemove(it.id) } },
                enabled = picked != null,
            )
            ToolButton(
                icon = FfIcons.Add,
                label = stringResource(R.string.editor_layers_add),
                onClick = onAdd,
                enabled = !full,
            )
        }
        if (full) {
            Text(
                text = pluralStringResource(R.plurals.editor_layers_full, ImageLayer.MAX_LAYERS, ImageLayer.MAX_LAYERS),
                modifier = Modifier.align(Alignment.CenterHorizontally),
                style = FrameflowTheme.typography.caption,
                color = colors.textTertiary,
            )
        }
    }
}

@Composable
private fun LayerRow(
    layer: LayerUi,
    selected: Boolean,
    onSelect: () -> Unit,
    onPreview: (ImageLayer) -> Unit,
    onUpdate: (ImageLayer) -> Unit,
    onRelink: () -> Unit,
) {
    val spacing = FrameflowTheme.spacing
    val colors = FrameflowTheme.colors
    val shape = FrameflowTheme.shapes.medium
    val name = layer.asset.displayName
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(shape)
                .background(if (selected) colors.surface2 else Color.Transparent)
                .selectable(selected = selected, onClick = onSelect)
                .testTag("layer_${layer.id}")
                .padding(spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            LayerThumbnail(layer)
            Column(Modifier.weight(1f)) {
                Text(
                    text = name,
                    style = FrameflowTheme.typography.caption,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (layer.offline) {
                    Text(
                        text = stringResource(R.string.editor_layer_offline),
                        style = FrameflowTheme.typography.caption,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (layer.offline) {
            FfButton(
                text = stringResource(R.string.editor_relink),
                onClick = onRelink,
                style = FfButtonStyle.Ghost,
                compact = true,
            )
        } else {
            // Dragged but not yet in the project; dropped when the project's opacity changes.
            var pending by remember(layer.layer.opacity) { mutableStateOf<Float?>(null) }
            val shown = pending ?: layer.layer.opacity
            FfSlider(
                value = shown,
                onValueChange = { value ->
                    pending = value
                    onPreview(layer.layer.copy(opacity = value))
                },
                contentDescription = stringResource(R.string.editor_layer_opacity, name),
                modifier = Modifier
                    .weight(SLIDER_WEIGHT)
                    .testTag("opacity_${layer.id}"),
                valueText = percentLabel(shown),
                onValueChangeFinished = {
                    pending?.let { value -> if (value != layer.layer.opacity) onUpdate(layer.layer.copy(opacity = value)) }
                },
            )
        }
    }
}

@Composable
private fun LayerThumbnail(layer: LayerUi) {
    val colors = FrameflowTheme.colors
    Box(
        modifier = Modifier
            .size(THUMBNAIL_SIZE)
            .clip(FrameflowTheme.shapes.small)
            .background(colors.surface3),
        contentAlignment = Alignment.Center,
    ) {
        if (layer.offline) {
            FfIconImage(FfIcons.Warning, contentDescription = null, modifier = Modifier.size(20.dp), tint = colors.textSecondary)
        } else {
            val asset = layer.asset
            val request = remember(asset.uri, asset.rotationDegrees) {
                ThumbnailRequest(asset.uri, MediaKind.IMAGE, THUMBNAIL_PX, asset.rotationDegrees)
            }
            AsyncImage(model = request, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(THUMBNAIL_SIZE))
        }
    }
}

private val LIST_MAX_HEIGHT = 176.dp
private val THUMBNAIL_SIZE = 40.dp
private const val THUMBNAIL_PX = 160
private const val SLIDER_WEIGHT = 1.2f
