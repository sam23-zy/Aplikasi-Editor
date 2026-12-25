package com.frameflow.studio.feature.editor.photo

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import com.frameflow.studio.core.model.PhotoText
import com.frameflow.studio.feature.editor.GroupHeading
import com.frameflow.studio.feature.editor.LayerUi
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.ToolButton
import com.frameflow.studio.feature.editor.ToolPanel
import com.frameflow.studio.feature.editor.canBeCutOut
import com.frameflow.studio.feature.editor.percentLabel

/**
 * The photo's texts and layers, each group top first, and what can be done with the picked one:
 * bring it forward or send it back within its group, delete it, and for a text, Edit, which
 * takes it up in the Text panel. Add image asks the gallery for more. [texts] and [layers] come
 * bottom first, as the project keeps them; the texts are drawn above every layer, so they come
 * first. [selectedId] names a layer or a text. An opacity drag is shown through [onPreview] and
 * becomes one edit on release.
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
    texts: List<PhotoText> = emptyList(),
    onSelectText: (String) -> Unit = {},
    onMoveText: (textId: String, toIndex: Int) -> Unit = { _, _ -> },
    onRemoveText: (textId: String) -> Unit = {},
    onEditText: (textId: String) -> Unit = {},
    onCutOut: ((layerId: String) -> Unit)? = null,
) {
    val spacing = FrameflowTheme.spacing
    val colors = FrameflowTheme.colors
    val textIndex = texts.indexOfFirst { it.id == selectedId }
    val layerIndex = layers.indexOfFirst { it.id == selectedId }
    // Where the picked item is in its own group, and how many that group has.
    val (index, groupSize) = when {
        textIndex >= 0 -> textIndex to texts.size
        layerIndex >= 0 -> layerIndex to layers.size
        else -> -1 to 0
    }
    val picked = index >= 0
    val move: (Int) -> Unit = { to ->
        if (textIndex >= 0) onMoveText(texts[textIndex].id, to) else if (layerIndex >= 0) onMove(layers[layerIndex].id, to)
    }
    val full = layers.size >= ImageLayer.MAX_LAYERS

    ToolPanel(title = stringResource(R.string.editor_tool_layers), onDone = onClose, modifier = modifier) {
        if (layers.isEmpty() && texts.isEmpty()) {
            Text(
                text = stringResource(R.string.editor_layers_empty),
                style = FrameflowTheme.typography.body,
                color = colors.textSecondary,
            )
        } else {
            // At most twenty of each: a plain column, every row there for TalkBack.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = LIST_MAX_HEIGHT)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                if (texts.isNotEmpty()) {
                    GroupHeading(stringResource(R.string.photo_layers_texts))
                    for (text in texts.asReversed()) {
                        key(text.id) {
                            TextRow(text = text, selected = text.id == selectedId, onSelect = { onSelectText(text.id) })
                        }
                    }
                    if (layers.isNotEmpty()) GroupHeading(stringResource(R.string.photo_layers_images))
                }
                for (layer in layers.asReversed()) {
                    key(layer.id) {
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
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            Row(
                Modifier
                    .horizontalScroll(rememberScrollState())
                    .widthIn(min = maxWidth),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                ToolButton(
                    icon = FfIcons.BringForward,
                    label = stringResource(R.string.editor_layer_forward),
                    onClick = { move(index + 1) },
                    enabled = picked && index < groupSize - 1,
                )
                ToolButton(
                    icon = FfIcons.SendBackward,
                    label = stringResource(R.string.editor_layer_backward),
                    onClick = { move(index - 1) },
                    enabled = picked && index > 0,
                )
                if (onCutOut != null && layers.isNotEmpty()) {
                    val layer = layers.getOrNull(layerIndex)
                    ToolButton(
                        icon = FfIcons.BackgroundRemove,
                        label = stringResource(R.string.editor_tool_cut_out),
                        onClick = { if (layer != null) onCutOut(layer.id) },
                        // A photo of the person's, there to read; the app's own pictures have nothing behind them to cut away.
                        enabled = layer != null && !layer.offline && layer.asset.canBeCutOut,
                    )
                }
                ToolButton(
                    icon = FfIcons.Delete,
                    label = stringResource(R.string.editor_tool_delete),
                    onClick = {
                        if (textIndex >= 0) onRemoveText(texts[textIndex].id) else if (layerIndex >= 0) onRemove(layers[layerIndex].id)
                    },
                    enabled = picked,
                )
                if (texts.isNotEmpty()) {
                    ToolButton(
                        icon = FfIcons.Edit,
                        label = stringResource(R.string.editor_text_tab_edit),
                        onClick = { if (textIndex >= 0) onEditText(texts[textIndex].id) },
                        enabled = textIndex >= 0,
                    )
                }
                ToolButton(
                    icon = FfIcons.Add,
                    label = stringResource(R.string.editor_layers_add),
                    onClick = onAdd,
                    enabled = !full,
                )
            }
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

/** A text on the photo, by its words. */
@Composable
private fun TextRow(text: PhotoText, selected: Boolean, onSelect: () -> Unit) {
    val spacing = FrameflowTheme.spacing
    val colors = FrameflowTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(FrameflowTheme.shapes.medium)
            .background(if (selected) colors.surface2 else Color.Transparent)
            .selectable(selected = selected, onClick = onSelect)
            .testTag("text_${text.id}")
            .padding(spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        Box(
            modifier = Modifier
                .size(THUMBNAIL_SIZE)
                .clip(FrameflowTheme.shapes.small)
                .background(colors.surface3),
            contentAlignment = Alignment.Center,
        ) {
            FfIconImage(FfIcons.Text, contentDescription = null, modifier = Modifier.size(20.dp), tint = colors.textSecondary)
        }
        Text(
            text = text.text,
            modifier = Modifier.weight(1f),
            style = FrameflowTheme.typography.caption,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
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

private val LIST_MAX_HEIGHT = 208.dp
private val THUMBNAIL_SIZE = 40.dp
private const val THUMBNAIL_PX = 160
private const val SLIDER_WEIGHT = 1.2f
