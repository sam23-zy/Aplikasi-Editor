package com.frameflow.studio.feature.editor.photo

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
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
import com.frameflow.studio.core.designsystem.icon.FfIcon
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.photo.PhotoPreview
import com.frameflow.studio.core.media.photo.PhotoSpec
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.EffectKind
import com.frameflow.studio.core.model.ImageLayer
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.PhotoBorder
import com.frameflow.studio.core.model.PhotoText
import com.frameflow.studio.core.model.TextClip
import com.frameflow.studio.feature.editor.ClipUi
import com.frameflow.studio.feature.editor.EditorActions
import com.frameflow.studio.feature.editor.EditorTool
import com.frameflow.studio.feature.editor.EditorUiState
import com.frameflow.studio.feature.editor.LayerUi
import com.frameflow.studio.feature.editor.PhotoUi
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.ToolButton
import com.frameflow.studio.feature.editor.color.AdjustPanel
import com.frameflow.studio.feature.editor.color.FiltersPanel
import com.frameflow.studio.feature.editor.crop.CropEditor
import com.frameflow.studio.feature.editor.effects.EffectsPanel
import com.frameflow.studio.feature.editor.text.TextPanel

/**
 * A photo project: the photo as edited, on its canvas, and its tools under it. Crop covers all of
 * it with its own editor; the canvas stays in place under it (hidden from TalkBack), so its
 * surface is not handed over again. In Layers the canvas's gestures pick and move layers and
 * texts, the texts above; with the Text panel open, texts only. An unavailable photo offers Relink.
 */
@Composable
internal fun PhotoEditor(
    state: EditorUiState,
    preview: PhotoPreview?,
    comparing: Boolean,
    actions: EditorActions,
    modifier: Modifier = Modifier,
    erasePicture: Bitmap? = null,
) {
    val photo = state.photo
    val editor = state.photoEditor
    val committed = editor?.spec?.takeIf { photo != null && !photo.offline }
    // A colour being dragged in Adjust, a layer or text being moved, faded or restyled, a border
    // being widened; the canvas shows them live, and each goes when its edit arrives.
    var draftGrade by remember(committed?.grade) { mutableStateOf<ColorGrade?>(null) }
    var draftLayer by remember(committed?.layers) { mutableStateOf<ImageLayer?>(null) }
    var draftText by remember(committed?.texts) { mutableStateOf<PhotoText?>(null) }
    var draftBorder by remember(committed?.border) { mutableStateOf<PhotoBorder?>(null) }
    val panelText = state.textPanel?.text?.takeIf { state.tool == EditorTool.TEXT }
    // Blank words are not kept, so while they are typed the text is left off the canvas.
    var blankWords by remember(panelText?.id, panelText?.text) { mutableStateOf(false) }
    val spec = committed?.withDrafts(draftGrade, draftLayer, draftText, draftBorder, hiddenTextId = panelText?.id?.takeIf { blankWords })
    val cropping = state.tool == EditorTool.CROP && spec != null && photo != null
    val layering = state.tool == EditorTool.LAYERS && spec != null && editor != null && !comparing
    val texting = state.tool == EditorTool.TEXT && spec != null && editor != null && !comparing
    // Erase is brushed on the whole photo upright, as it is sent, in place of the edited photo.
    val erase = state.erase?.takeIf { state.tool == EditorTool.ERASE && spec != null }
    val close = { actions.openTool(null) }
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
                } else if (erase != null) {
                    BrushCanvas(
                        picture = erasePicture,
                        photoWidth = erase.photoWidth,
                        photoHeight = erase.photoHeight,
                        strokes = erase.strokes,
                        radius = erase.radius,
                        eraser = erase.eraser,
                        enabled = state.work == null,
                        onStroke = actions::addBrushStroke,
                        modifier = Modifier.fillMaxSize(),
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
                            if ((layering || texting) && editor != null) {
                                val texts = spec.texts.mapNotNull { text -> editor.textBoxes[text.id]?.let { CanvasItem.Text(text, it) } }
                                val items = if (texting) texts else spec.layers.map { CanvasItem.Layer(it.layer, aspects[it.layer.id] ?: 1f) } + texts
                                val selectedId = if (texting) editor.selectedTextId else editor.selectedLayerId ?: editor.selectedTextId
                                LayerOverlay(
                                    frame = frame,
                                    items = items,
                                    selectedId = selectedId,
                                    description = items.firstOrNull { it.id == selectedId }?.let { describe(it, layerUis) },
                                    onSelect = { id ->
                                        when {
                                            texts.any { it.id == id } -> actions.selectPhotoText(id)
                                            // With the Text panel open a tap on nothing keeps the text (keepOnMiss).
                                            else -> actions.selectLayer(id)
                                        }
                                    },
                                    onMove = { item ->
                                        when (item) {
                                            is CanvasItem.Layer -> draftLayer = item.layer
                                            is CanvasItem.Text -> draftText = item.text
                                        }
                                    },
                                    onMoved = { item ->
                                        when (item) {
                                            is CanvasItem.Layer -> {
                                                draftLayer = item.layer
                                                actions.updateLayer(item.layer)
                                            }
                                            is CanvasItem.Text -> {
                                                draftText = item.text
                                                actions.updatePhotoText(item.text)
                                            }
                                        }
                                    },
                                    keepOnMiss = texting,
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
                    state.tool == EditorTool.INFO -> PhotoInfo(photo, onDone = close)
                    state.tool == EditorTool.ADJUST && committed != null -> AdjustPanel(
                        grade = committed.grade,
                        onPreview = { draftGrade = it },
                        onCommit = actions::setPhotoGrade,
                        onClose = close,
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
                        onClose = close,
                    )
                    state.tool == EditorTool.LAYERS && committed != null && editor != null -> LayersPanel(
                        layers = editor.layers,
                        selectedId = editor.selectedLayerId ?: editor.selectedTextId,
                        onSelect = actions::selectLayer,
                        onUpdate = actions::updateLayer,
                        onMove = actions::moveLayer,
                        onRemove = actions::removeLayer,
                        onAdd = actions::addLayers,
                        onRelink = { actions.relink(it, MediaKind.IMAGE) },
                        onClose = close,
                        onPreview = { draftLayer = it },
                        texts = editor.edit.texts,
                        onSelectText = actions::selectPhotoText,
                        onMoveText = actions::movePhotoText,
                        onRemoveText = actions::removePhotoText,
                        onEditText = { id ->
                            actions.selectPhotoText(id)
                            actions.openTool(EditorTool.TEXT)
                        },
                        onCutOut = actions::cutOutLayer,
                    )
                    state.tool == EditorTool.TEXT && committed != null && panelText != null -> TextPanel(
                        panel = state.textPanel,
                        onTab = actions::setTextTab,
                        onType = { words ->
                            blankWords = words.isBlank()
                            actions.typePhotoText(panelText.id, words)
                        },
                        onPreview = { tried -> draftText = tried?.asPhotoText() },
                        onChange = { changed -> actions.updatePhotoText(changed.asPhotoText()) },
                        onImportFont = actions::importFont,
                        onDeleteFont = actions::deleteFont,
                        onDone = close,
                        showAnimation = false,
                    )
                    state.tool == EditorTool.EFFECTS && committed != null && editor != null -> EffectsPanel(
                        effects = editor.edit.effects,
                        kinds = PhotoEffectKinds,
                        onEffects = actions::setPhotoEffects,
                        onFull = actions::effectsFull,
                        onDone = close,
                        limit = R.plurals.photo_message_effects_full,
                    )
                    state.tool == EditorTool.RETOUCH && committed != null && state.retouch != null -> RetouchPanel(
                        retouch = state.retouch,
                        onPreview = actions::previewRetouch,
                        onCommit = actions::commitRetouch,
                        onFindAgain = actions::findFaces,
                        onRemove = actions::removeRetouch,
                        onDone = close,
                    )
                    erase != null && committed != null -> ErasePanel(
                        erase = erase,
                        onEraser = actions::setEraser,
                        onSize = actions::setBrushSize,
                        onClear = actions::clearBrush,
                        onRemove = actions::removeBrushed,
                        onAddKey = actions::openAiProviders,
                        onDone = close,
                    )
                    state.tool == EditorTool.UPSCALE && committed != null && state.upscale != null -> UpscalePanel(
                        upscale = state.upscale,
                        onFactor = actions::setUpscaleFactor,
                        onUpscale = actions::upscalePhoto,
                        onAddKey = actions::openAiProviders,
                        onDone = close,
                    )
                    state.tool == EditorTool.ENHANCE && committed != null && state.enhance != null -> EnhancePanel(
                        enhance = state.enhance,
                        onDescription = actions::setEnhanceDescription,
                        onEnhance = actions::enhancePhoto,
                        onAddKey = actions::openAiProviders,
                        onDone = close,
                    )
                    state.tool == EditorTool.CUT_OUT && committed != null && state.cutout != null -> CutoutPanel(
                        cutout = state.cutout,
                        onBackground = actions::setCutoutBackground,
                        onPickPhoto = actions::pickCutoutPhoto,
                        onPreviewEdge = actions::previewCutout,
                        onCommitEdge = actions::commitCutout,
                        onPreviewBlur = actions::previewCutoutBlur,
                        onFindAgain = actions::findSubject,
                        onRemove = actions::removeCutout,
                        onDone = close,
                    )
                    state.tool == EditorTool.BORDER && committed != null && editor != null -> BorderPanel(
                        border = editor.edit.border,
                        onBorder = actions::setPhotoBorder,
                        onDone = close,
                        onPreview = { draftBorder = it },
                    )
                    else -> PhotoTools(canEdit = spec != null, onTool = actions::openTool, onAddText = actions::addPhotoText)
                }
            }
        }
        if (cropping) {
            CropEditor(
                clip = photoClip(photo!!, spec!!),
                playheadUs = 0,
                onApply = actions::setPhotoTransform,
                onClose = close,
                modifier = Modifier.matchParentSize(),
                perspective = committed?.perspective,
                onPerspective = actions::setPhotoPerspective,
            )
        }
    }
}

/** The effects a photo can take: those that do not move. */
private val PhotoEffectKinds = EffectKind.entries.filter { it.forPhotos }

/** What TalkBack calls the picked layer or text. */
@Composable
private fun describe(item: CanvasItem, layers: List<LayerUi>): String? = when (item) {
    is CanvasItem.Layer -> layers.firstOrNull { it.id == item.id }?.asset?.displayName?.let { stringResource(R.string.editor_layer_description, it) }
    is CanvasItem.Text -> stringResource(R.string.editor_text_description, item.text.text)
}

/** [this] with what is being dragged, tried or typed in place of what the project has; [hiddenTextId]'s text is left off. */
private fun PhotoSpec.withDrafts(
    grade: ColorGrade?,
    layer: ImageLayer?,
    text: PhotoText?,
    border: PhotoBorder?,
    hiddenTextId: String?,
): PhotoSpec {
    if (grade == null && layer == null && text == null && border == null && hiddenTextId == null) return this
    return copy(
        grade = grade ?: this.grade,
        layers = if (layer == null) layers else layers.map { if (it.layer.id == layer.id) it.copy(layer = layer) else it },
        texts = texts.mapNotNull { shown ->
            when (shown.id) {
                hiddenTextId -> null
                text?.id -> text
                else -> shown
            }
        },
        border = border ?: this.border,
    )
}

/** A text as the Text panel hands it back: the photo keeps no time. */
private fun TextClip.asPhotoText() = PhotoText(id = id, text = text, style = style, placement = placement)

/**
 * The photo tools, in a row that scrolls sideways: Crop, Adjust, Filters, Cut out, Retouch, Erase,
 * Upscale, Enhance, Layers, Text, Effects and Border while the photo can be opened, and Info. Text
 * adds words; words already on the photo are taken up from the canvas or the Layers panel. Cut out
 * finds the subject, and Retouch the faces, the first time each is opened; Erase, Upscale and
 * Enhance send the photo to Stability AI.
 */
@Composable
private fun PhotoTools(canEdit: Boolean, onTool: (EditorTool) -> Unit, onAddText: () -> Unit) {
    val spacing = FrameflowTheme.spacing
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .widthIn(min = maxWidth)
                .padding(horizontal = spacing.sm, vertical = spacing.xs),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            if (canEdit) {
                PhotoTool(FfIcons.Crop, R.string.editor_tool_crop, "tool_crop") { onTool(EditorTool.CROP) }
                PhotoTool(FfIcons.Adjust, R.string.editor_tool_adjust, "tool_adjust") { onTool(EditorTool.ADJUST) }
                PhotoTool(FfIcons.Filters, R.string.editor_tool_filters, "tool_filters") { onTool(EditorTool.FILTERS) }
                PhotoTool(FfIcons.BackgroundRemove, R.string.editor_tool_cut_out, "tool_cut_out") { onTool(EditorTool.CUT_OUT) }
                PhotoTool(FfIcons.Portrait, R.string.editor_tool_retouch, "tool_retouch") { onTool(EditorTool.RETOUCH) }
                PhotoTool(FfIcons.ObjectRemove, R.string.editor_tool_erase, "tool_erase") { onTool(EditorTool.ERASE) }
                PhotoTool(FfIcons.Upscale, R.string.editor_tool_upscale, "tool_upscale") { onTool(EditorTool.UPSCALE) }
                PhotoTool(FfIcons.Enhance, R.string.editor_tool_enhance, "tool_enhance") { onTool(EditorTool.ENHANCE) }
                PhotoTool(FfIcons.Layers, R.string.editor_tool_layers, "tool_layers") { onTool(EditorTool.LAYERS) }
                PhotoTool(FfIcons.Text, R.string.editor_tool_text, "tool_text", onAddText)
                PhotoTool(FfIcons.Effects, R.string.editor_tool_effects, "tool_effects") { onTool(EditorTool.EFFECTS) }
                PhotoTool(FfIcons.Border, R.string.photo_tool_border, "tool_border") { onTool(EditorTool.BORDER) }
            }
            PhotoTool(FfIcons.Info, R.string.editor_tool_info, "tool_info") { onTool(EditorTool.INFO) }
        }
    }
}

@Composable
private fun PhotoTool(icon: FfIcon, @StringRes label: Int, tag: String, onClick: () -> Unit) {
    ToolButton(icon = icon, label = stringResource(label), onClick = onClick, modifier = Modifier.testTag(tag))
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
