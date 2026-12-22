package com.frameflow.studio.feature.editor.photo

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.component.FfDivider
import com.frameflow.studio.core.designsystem.component.FfEmptyState
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.photo.PhotoPreview
import com.frameflow.studio.core.media.photo.PhotoSpec
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.ImageLayer
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.feature.editor.ClipUi
import com.frameflow.studio.feature.editor.EditorActions
import com.frameflow.studio.feature.editor.EditorTool
import com.frameflow.studio.feature.editor.EditorUiState
import com.frameflow.studio.feature.editor.PhotoUi
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.ToolButton
import com.frameflow.studio.feature.editor.color.AdjustPanel
import com.frameflow.studio.feature.editor.color.FiltersPanel
import com.frameflow.studio.feature.editor.crop.CropEditor

/**
 * A photo project: the photo as edited, on its canvas, and its tools under it. Crop covers all of
 * it with its own editor; the canvas stays in place under it (hidden from TalkBack), so its
 * surface is not handed over again. In Layers the canvas's gestures pick and move layers. An
 * unavailable photo offers Relink.
 */
@Composable
internal fun PhotoEditor(
    state: EditorUiState,
    preview: PhotoPreview?,
    comparing: Boolean,
    actions: EditorActions,
    modifier: Modifier = Modifier,
) {
    val photo = state.photo
    val editor = state.photoEditor
    val committed = editor?.spec?.takeIf { photo != null && !photo.offline }
    // A colour being dragged in Adjust, or a layer being moved or faded; the canvas shows them
    // live, and each goes when its edit arrives.
    var draftGrade by remember(committed?.grade) { mutableStateOf<ColorGrade?>(null) }
    var draftLayer by remember(committed?.layers) { mutableStateOf<ImageLayer?>(null) }
    val spec = committed?.let { spec ->
        val graded = draftGrade?.let { spec.copy(grade = it) } ?: spec
        draftLayer?.let { draft -> graded.copy(layers = graded.layers.map { if (it.layer.id == draft.id) it.copy(layer = draft) else it }) }
            ?: graded
    }
    val cropping = state.tool == EditorTool.CROP && spec != null && photo != null
    val layering = state.tool == EditorTool.LAYERS && spec != null && editor != null && !comparing
    Box(modifier) {
        Column(
            Modifier
                .fillMaxSize()
                .then(if (cropping) Modifier.clearAndSetSemantics {} else Modifier),
        ) {
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                if (spec == null) {
                    FfEmptyState(
                        icon = FfIcons.Warning,
                        title = stringResource(R.string.editor_photo_unavailable),
                        message = stringResource(R.string.editor_photo_unavailable_message),
                        actionLabel = photo?.let { stringResource(R.string.editor_relink) },
                        onAction = photo?.let { { actions.relink(it.assetId, MediaKind.IMAGE) } },
                    )
                } else {
                    val layerUis = editor?.layers.orEmpty()
                    val aspects = remember(layerUis) { aspectsOf(layerUis) }
                    PhotoCanvas(
                        spec = spec,
                        preview = preview,
                        before = comparing,
                        modifier = Modifier.fillMaxSize(),
                        overlay = { frame ->
                            if (layering) {
                                val selectedId = editor?.selectedLayerId
                                LayerOverlay(
                                    frame = frame,
                                    layers = spec.layers.map { it.layer },
                                    aspects = aspects,
                                    selectedId = selectedId,
                                    selectedName = layerUis.firstOrNull { it.id == selectedId }?.asset?.displayName,
                                    onSelect = actions::selectLayer,
                                    onMove = { draftLayer = it },
                                    onMoved = {
                                        draftLayer = it
                                        actions.updateLayer(it)
                                    },
                                )
                            }
                        },
                    )
                    if (comparing) {
                        OriginalLabel(
                            Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = FrameflowTheme.spacing.md),
                        )
                    }
                }
            }
            if (photo != null && !cropping) {
                FfDivider()
                when {
                    state.tool == EditorTool.INFO -> PhotoInfo(photo, onDone = { actions.openTool(null) })
                    state.tool == EditorTool.ADJUST && committed != null -> AdjustPanel(
                        grade = committed.grade,
                        onPreview = { draftGrade = it },
                        onCommit = actions::setPhotoGrade,
                        onClose = { actions.openTool(null) },
                    )
                    state.tool == EditorTool.FILTERS && committed != null -> FiltersPanel(
                        state = state.looks.filtersFor(committed.grade),
                        onPreview = { draftGrade = it },
                        onCommit = actions::setPhotoGrade,
                        onImport = actions::importLut,
                        onSavePreset = actions::savePreset,
                        onRenameLut = actions::renameLut,
                        onDeleteLut = actions::deleteLut,
                        onRenamePreset = actions::renamePreset,
                        onDeletePreset = actions::deletePreset,
                        onClose = { actions.openTool(null) },
                    )
                    state.tool == EditorTool.LAYERS && committed != null && editor != null -> LayersPanel(
                        layers = editor.layers,
                        selectedId = editor.selectedLayerId,
                        onSelect = actions::selectLayer,
                        onUpdate = actions::updateLayer,
                        onMove = actions::moveLayer,
                        onRemove = actions::removeLayer,
                        onAdd = actions::addLayers,
                        onRelink = { actions.relink(it, MediaKind.IMAGE) },
                        onClose = { actions.openTool(null) },
                        onPreview = { draftLayer = it },
                    )
                    else -> PhotoTools(canEdit = spec != null, onTool = actions::openTool)
                }
            }
        }
        if (cropping) {
            CropEditor(
                clip = photoClip(photo!!, spec!!),
                playheadUs = 0,
                onApply = actions::setPhotoTransform,
                onClose = { actions.openTool(null) },
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

/** The photo tools: Crop, Adjust, Filters and Layers while the photo can be opened, and Info. */
@Composable
private fun PhotoTools(canEdit: Boolean, onTool: (EditorTool) -> Unit) {
    val spacing = FrameflowTheme.spacing
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .widthIn(min = maxWidth)
                .padding(horizontal = spacing.sm, vertical = spacing.xs),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            if (canEdit) {
                ToolButton(
                    icon = FfIcons.Crop,
                    label = stringResource(R.string.editor_tool_crop),
                    onClick = { onTool(EditorTool.CROP) },
                    modifier = Modifier.testTag("tool_crop"),
                )
                ToolButton(
                    icon = FfIcons.Adjust,
                    label = stringResource(R.string.editor_tool_adjust),
                    onClick = { onTool(EditorTool.ADJUST) },
                    modifier = Modifier.testTag("tool_adjust"),
                )
                ToolButton(
                    icon = FfIcons.Filters,
                    label = stringResource(R.string.editor_tool_filters),
                    onClick = { onTool(EditorTool.FILTERS) },
                    modifier = Modifier.testTag("tool_filters"),
                )
                ToolButton(
                    icon = FfIcons.Layers,
                    label = stringResource(R.string.editor_tool_layers),
                    onClick = { onTool(EditorTool.LAYERS) },
                    modifier = Modifier.testTag("tool_layers"),
                )
            }
            ToolButton(
                icon = FfIcons.Info,
                label = stringResource(R.string.editor_tool_info),
                onClick = { onTool(EditorTool.INFO) },
                modifier = Modifier.testTag("tool_info"),
            )
        }
    }
}

@Composable
private fun OriginalLabel(modifier: Modifier = Modifier) {
    val spacing = FrameflowTheme.spacing
    Text(
        text = stringResource(R.string.editor_compare_original),
        modifier = modifier
            .clip(CircleShape)
            .background(FrameflowTheme.colors.surface2)
            .padding(horizontal = spacing.md, vertical = spacing.xs),
        style = FrameflowTheme.typography.caption,
        color = FrameflowTheme.colors.textPrimary,
    )
}

/**
 * Shows the original while held. TalkBack cannot hold, so its double tap turns the original on,
 * and the next one off.
 */
@Composable
internal fun CompareButton(comparing: Boolean, onCompare: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.editor_compare)
    val shown = stringResource(R.string.editor_compare_original)
    val current by rememberUpdatedState(comparing)
    val change by rememberUpdatedState(onCompare)
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown()
                    change(true)
                    waitForUpOrCancellation()
                    change(false)
                }
            }
            .semantics {
                contentDescription = label
                role = Role.Button
                if (comparing) stateDescription = shown
                onClick {
                    change(!current)
                    true
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        FfIconImage(
            FfIcons.Compare,
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint = if (comparing) FrameflowTheme.colors.accent else FrameflowTheme.colors.textPrimary,
        )
    }
}

/** The photo as a clip, so the crop editor can work on it as on any clip. */
private fun photoClip(photo: PhotoUi, spec: PhotoSpec) = ClipUi(
    clip = Clip(id = photo.assetId, assetId = photo.assetId, startUs = 0, sourceStartUs = 0, sourceEndUs = 1, transform = spec.transform),
    asset = MediaAsset(
        id = photo.assetId,
        uri = spec.base.uri,
        kind = MediaKind.IMAGE,
        displayName = photo.displayName,
        width = spec.base.storedSize.width,
        height = spec.base.storedSize.height,
        rotationDegrees = spec.base.rotationDegrees,
    ),
    offline = false,
)
