package com.frameflow.studio.feature.editor

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.icon.FfIcon
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.EffectKind
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.MAX_REVERSE_US
import com.frameflow.studio.core.model.MIN_SCENES_CLIP_US
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.placementAt
import com.frameflow.studio.feature.editor.art.BackgroundsPanel
import com.frameflow.studio.feature.editor.art.FramesPanel
import com.frameflow.studio.feature.editor.art.ShapesPanel
import com.frameflow.studio.feature.editor.art.StickersPanel
import com.frameflow.studio.feature.editor.audio.AudioMenuPanel
import com.frameflow.studio.feature.editor.audio.RecordTool
import com.frameflow.studio.feature.editor.audio.SoundsPanel
import com.frameflow.studio.feature.editor.audio.VoiceoverPanel
import com.frameflow.studio.feature.editor.captions.CaptionsPanel
import com.frameflow.studio.feature.editor.color.AdjustPanel
import com.frameflow.studio.feature.editor.color.FiltersPanel
import com.frameflow.studio.feature.editor.effects.EffectsPanel
import com.frameflow.studio.feature.editor.overlay.ChromaKeyPanel
import com.frameflow.studio.feature.editor.overlay.MaskPanel
import com.frameflow.studio.feature.editor.overlay.OpacityPanel
import com.frameflow.studio.feature.editor.text.TextPanel
import com.frameflow.studio.feature.editor.text.TextTab
import com.frameflow.studio.feature.editor.transform.TransformPanel
import com.frameflow.studio.feature.editor.transitions.TransitionsPanel
import kotlin.math.roundToInt

/** A tool in the row under the timeline; its test tag is `tool_<tag>`. */
internal enum class Tool(val tag: String, val icon: FfIcon, @StringRes val label: Int) {
    SPLIT("split", FfIcons.Split, R.string.editor_tool_split),
    SCENES("scenes", FfIcons.SceneDetection, R.string.editor_tool_scenes),
    SPEED("speed", FfIcons.Speed, R.string.editor_tool_speed),
    VOLUME("volume", FfIcons.VolumeOn, R.string.editor_tool_volume),
    OPACITY("opacity", FfIcons.Opacity, R.string.editor_tool_opacity),
    CHROMA_KEY("chroma_key", FfIcons.ChromaKey, R.string.editor_tool_chroma_key),
    MASK("mask", FfIcons.Mask, R.string.editor_tool_mask),
    CUT_OUT("cut_out", FfIcons.BackgroundRemove, R.string.editor_tool_cut_out),
    TRANSFORM("transform", FfIcons.Transform, R.string.editor_tool_transform),
    EXTRACT_AUDIO("extract_audio", FfIcons.ExtractAudio, R.string.editor_tool_extract_audio),
    DURATION("duration", FfIcons.Timer, R.string.editor_tool_duration),
    REPLACE("replace", FfIcons.Swap, R.string.editor_tool_replace),
    CROP("crop", FfIcons.Crop, R.string.editor_tool_crop),
    ADJUST("adjust", FfIcons.Adjust, R.string.editor_tool_adjust),
    FILTERS("filters", FfIcons.Filters, R.string.editor_tool_filters),
    EFFECTS("effects", FfIcons.Effects, R.string.editor_tool_effects),
    FREEZE("freeze", FfIcons.Freeze, R.string.editor_tool_freeze),
    REVERSE("reverse", FfIcons.Reverse, R.string.editor_tool_reverse),
    DUPLICATE("duplicate", FfIcons.Duplicate, R.string.editor_tool_duplicate),
    DELETE("delete", FfIcons.Delete, R.string.editor_tool_delete),
    RELINK("relink", FfIcons.Link, R.string.editor_relink),
    ADD("add", FfIcons.Add, R.string.editor_add_media),
    OVERLAY("overlay", FfIcons.Overlay, R.string.editor_tool_overlay),
    STICKERS("stickers", FfIcons.Sticker, R.string.editor_tool_stickers),
    SHAPES("shapes", FfIcons.Shapes, R.string.editor_tool_shapes),
    FRAMES("frames", FfIcons.Frame, R.string.editor_tool_frames),
    BACKGROUNDS("backgrounds", FfIcons.Background, R.string.editor_tool_backgrounds),
    AUDIO("audio", FfIcons.Music, R.string.editor_tool_audio),
    TEXT("text", FfIcons.Text, R.string.editor_tool_text),
    CAPTIONS("captions", FfIcons.Subtitles, R.string.editor_tool_captions),
    RATIO("ratio", FfIcons.AspectRatio, R.string.editor_tool_ratio),
    TEXT_EDIT("text_edit", FfIcons.Edit, R.string.editor_text_tab_edit),
    FONT("font", FfIcons.Font, R.string.editor_text_tab_font),
    STYLE("style", FfIcons.TextStyle, R.string.editor_text_tab_style),
    ANIMATION("animation", FfIcons.Animation, R.string.editor_text_tab_animation),
}

/**
 * The tools for what is selected: a main clip's ([toolsFor] of it), an overlay's, a sound's on a
 * sound lane, a title's, a caption cue's, or, with nothing selected (or an item that has no tools
 * here yet), Split for the clip under the playhead and ways to add media, an overlay, sound, a title,
 * captions, the app's stickers, shapes, frames and backgrounds, and a frame shape. The everyday
 * tools come first, so they are on screen without scrolling.
 */
internal fun toolsFor(selection: Selection?): List<Tool> = when (selection) {
    is Selection.MainClip -> toolsFor(selection.clip)
    is Selection.LaneClip -> when (selection.kind) {
        TrackKind.AUDIO -> soundToolsFor(selection.item)
        TrackKind.OVERLAY -> overlayToolsFor(selection.item)
        else -> NOTHING_SELECTED
    }
    is Selection.Text -> TITLE_TOOLS
    is Selection.Caption -> CUE_TOOLS
    else -> NOTHING_SELECTED
}

private val NOTHING_SELECTED = listOf(
    Tool.SPLIT, Tool.ADD, Tool.OVERLAY, Tool.AUDIO, Tool.TEXT, Tool.CAPTIONS, Tool.STICKERS, Tool.SHAPES, Tool.FRAMES, Tool.BACKGROUNDS,
    Tool.RATIO,
)

/** A title's: its words, font, style and animation each open the Text panel at that tab. */
private val TITLE_TOOLS = listOf(Tool.TEXT_EDIT, Tool.FONT, Tool.STYLE, Tool.ANIMATION, Tool.SPLIT, Tool.DUPLICATE, Tool.DELETE)

/** A caption cue's: Captions opens the panel at it, where it is edited among the others. */
private val CUE_TOOLS = listOf(Tool.CAPTIONS, Tool.DELETE)

/**
 * A main clip's tools: photos get Duration where videos get Speed and Volume, a video without
 * sound gets no Volume, one whose sound plays can have it extracted, and an offline clip can only
 * be relinked or deleted. A video of at least [MIN_SCENES_CLIP_US] gets Scenes by Split. Replace,
 * which puts other media in the clip's place, follows the timing tools; Transform, which frames
 * the clip, sits by Crop; Effects follows the colour tools, then a video's Freeze and Reverse (not
 * for more than [MAX_REVERSE_US] of source, unless it is reversed already and can go back).
 */
internal fun toolsFor(clip: ClipUi): List<Tool> = when {
    clip.offline -> listOf(Tool.RELINK, Tool.DELETE)
    clip.kind == MediaKind.IMAGE -> listOf(
        Tool.SPLIT, Tool.DURATION, Tool.REPLACE, Tool.TRANSFORM, Tool.CROP, Tool.ADJUST, Tool.FILTERS, Tool.EFFECTS, Tool.DUPLICATE, Tool.DELETE,
    )
    clip.hasSound -> listOfNotNull(
        Tool.SPLIT,
        Tool.SCENES.takeIf { clip.hasScenesToFind },
        Tool.SPEED,
        Tool.VOLUME,
        // Extracting moves the sound that plays; a silenced video has none to move.
        Tool.EXTRACT_AUDIO.takeIf { clip.clip.volume > 0f },
        Tool.REPLACE,
        Tool.TRANSFORM,
        Tool.CROP,
        Tool.ADJUST,
        Tool.FILTERS,
        Tool.EFFECTS,
        Tool.FREEZE,
        Tool.REVERSE.takeIf { clip.isReversible },
        Tool.DUPLICATE,
        Tool.DELETE,
    )
    else -> listOfNotNull(
        Tool.SPLIT,
        Tool.SCENES.takeIf { clip.hasScenesToFind },
        Tool.SPEED,
        Tool.REPLACE,
        Tool.TRANSFORM,
        Tool.CROP,
        Tool.ADJUST,
        Tool.FILTERS,
        Tool.EFFECTS,
        Tool.FREEZE,
        Tool.REVERSE.takeIf { clip.isReversible },
        Tool.DUPLICATE,
        Tool.DELETE,
    )
}

/** A video Scenes looks through: one at least [MIN_SCENES_CLIP_US] long on the timeline. */
private val ClipUi.hasScenesToFind: Boolean
    get() = kind == MediaKind.VIDEO && clip.durationUs >= MIN_SCENES_CLIP_US

/** A video Reverse is offered for: one already reversed, or one showing at most [MAX_REVERSE_US] of source. */
private val ClipUi.isReversible: Boolean
    get() = kind == MediaKind.VIDEO && (clip.reversedFrom != null || clip.sourceEndUs - clip.sourceStartUs <= MAX_REVERSE_US)

/** Whether [this] tool can act now; the view model says when Split, Freeze and Reverse can. */
internal fun Tool.isEnabledIn(state: EditorUiState): Boolean = when (this) {
    Tool.SPLIT -> state.canSplit
    Tool.FREEZE -> state.canFreeze
    Tool.REVERSE -> state.canReverse
    else -> true
}

/**
 * A photo or video over the picture: a main clip's tools with Opacity, Chroma key and Mask, then
 * a photo's Cut out (for a photo of the person's, not the app's art or a picture already cut out),
 * and a video's Reverse and Extract audio after the colour tools and Effects; no Duration, as an
 * overlay is made longer or shorter by trimming it, and no Freeze, as a frozen frame goes on the
 * main track.
 */
private fun overlayToolsFor(item: LaneItemUi): List<Tool> {
    val clip = item.toClipUi() ?: return listOf(Tool.DELETE)
    return when {
        clip.offline -> listOf(Tool.RELINK, Tool.DELETE)
        clip.kind == MediaKind.IMAGE -> listOfNotNull(
            Tool.SPLIT,
            Tool.OPACITY,
            Tool.CHROMA_KEY,
            Tool.MASK,
            Tool.CUT_OUT.takeIf { clip.asset.canBeCutOut },
            Tool.CROP,
            Tool.ADJUST,
            Tool.FILTERS,
            Tool.EFFECTS,
            Tool.DUPLICATE,
            Tool.DELETE,
        )
        else -> listOfNotNull(
            Tool.SPLIT,
            Tool.SPEED,
            Tool.VOLUME.takeIf { clip.hasSound },
            Tool.OPACITY,
            Tool.CHROMA_KEY,
            Tool.MASK,
            Tool.CROP,
            Tool.ADJUST,
            Tool.FILTERS,
            Tool.EFFECTS,
            Tool.REVERSE.takeIf { clip.isReversible },
            // Extracting moves the sound that plays; a silenced video has none to move.
            Tool.EXTRACT_AUDIO.takeIf { clip.hasSound && clip.clip.volume > 0f },
            Tool.DUPLICATE,
            Tool.DELETE,
        )
    }
}

/** A clip on a sound lane: sound has no picture to crop or colour. */
private fun soundToolsFor(item: LaneItemUi): List<Tool> =
    if (item.offline) listOf(Tool.RELINK, Tool.DELETE) else listOf(Tool.SPLIT, Tool.VOLUME, Tool.SPEED, Tool.DUPLICATE, Tool.DELETE)

/** The tool row for what is selected, or the open tool's panel in its place. */
@Composable
internal fun EditorTools(state: EditorUiState, actions: EditorActions, modifier: Modifier = Modifier) {
    val clip = state.toolClip
    val close = { actions.openTool(null) }
    when (state.tool) {
        EditorTool.RATIO -> return RatioPanel(
            current = state.aspect,
            original = originalAspect(state.clips),
            onRatio = actions::setAspect,
            onSmartCrop = actions::smartCrop,
            onDone = close,
            modifier = modifier,
        )
        EditorTool.AUDIO -> return AudioMenuPanel(
            onMusic = actions::addMusic,
            onSounds = { actions.openTool(EditorTool.SOUNDS) },
            onRecord = { actions.openTool(EditorTool.RECORD) },
            onVoiceover = { actions.openTool(EditorTool.VOICEOVER) },
            onDone = close,
            modifier = modifier,
        )
        EditorTool.SOUNDS -> return SoundsPanel(
            playing = state.playingSound,
            onPlay = actions::previewSound,
            onAdd = actions::addSound,
            onDone = close,
            modifier = modifier,
        )
        EditorTool.STICKERS -> return StickersPanel(onAdd = actions::addSticker, onDone = close, modifier = modifier)
        EditorTool.SHAPES -> return ShapesPanel(
            choice = state.shape,
            onAdd = actions::addShape,
            onColor = actions::setShapeColor,
            onFilled = actions::setShapeFilled,
            onDone = close,
            modifier = modifier,
        )
        EditorTool.FRAMES -> return FramesPanel(aspect = state.aspect, onAdd = actions::addFrame, onDone = close, modifier = modifier)
        EditorTool.BACKGROUNDS -> return BackgroundsPanel(
            aspect = state.aspect,
            canvasArgb = state.canvasArgb,
            onCard = actions::addBackground,
            onCanvas = actions::setCanvasColor,
            onDone = close,
            modifier = modifier,
        )
        EditorTool.RECORD -> return RecordTool(
            recording = state.recording,
            canReduceNoise = state.canReduceNoise,
            onStart = actions::startRecording,
            onStop = actions::stopRecording,
            onCancel = actions::cancelRecording,
            onDone = close,
            modifier = modifier,
        )
        EditorTool.TEXT -> state.textPanel?.let { panel ->
            return TextPanel(
                panel = panel,
                onTab = actions::setTextTab,
                onType = { actions.typeText(panel.text.id, it) },
                onPreview = actions::previewText,
                onChange = actions::updateText,
                onImportFont = actions::importFont,
                onDeleteFont = actions::deleteFont,
                onDone = close,
                modifier = modifier,
            )
        }
        EditorTool.CAPTIONS -> state.captions?.let { captions ->
            return CaptionsPanel(captions = captions, playheadUs = state.playheadUs, actions = actions, modifier = modifier)
        }
        EditorTool.VOICEOVER -> state.voiceover?.let { voiceover ->
            return VoiceoverPanel(
                voiceover = voiceover,
                onPreview = actions::previewVoiceover,
                onStop = actions::stopVoiceover,
                onAdd = actions::addVoiceover,
                onDone = close,
                modifier = modifier,
            )
        }
        EditorTool.TRANSITION -> state.transitionPanel?.let { panel ->
            return TransitionsPanel(panel = panel, actions = actions, modifier = modifier)
        }
        else -> Unit
    }
    val tool = state.tool
    if (tool == null || clip == null) {
        ToolRow(state, clip, actions, modifier)
        return
    }
    when (tool) {
        EditorTool.SPEED -> SpeedPanel(clip, onSpeed = { actions.setSpeed(clip.id, it) }, onDone = close, modifier = modifier)
        EditorTool.VOLUME -> VolumePanel(
            clip = clip,
            onVolume = { actions.setVolume(clip.id, it) },
            onFades = { fadeInUs, fadeOutUs -> actions.setFades(clip.id, fadeInUs, fadeOutUs) },
            onDone = close,
            modifier = modifier,
        )
        EditorTool.OPACITY -> OpacityPanel(
            clipId = clip.id,
            opacityPercent = (clip.placementAtPlayhead(state.playheadUs).opacity * PERCENT).roundToInt(),
            onCommit = { actions.setOpacity(clip.id, it) },
            onDone = close,
            modifier = modifier,
        )
        EditorTool.CHROMA_KEY -> ChromaKeyPanel(
            key = clip.clip.chromaKey,
            picking = state.pickingKeyColour,
            onKey = { actions.setChromaKey(clip.id, it) },
            onPick = actions::pickKeyColour,
            onDone = close,
            modifier = modifier,
        )
        EditorTool.MASK -> MaskPanel(
            mask = clip.clip.mask,
            onMask = { actions.setMask(clip.id, it) },
            onDone = close,
            modifier = modifier,
        )
        EditorTool.TRANSFORM -> {
            val placement = clip.placementAtPlayhead(state.playheadUs)
            TransformPanel(
                zoomPercent = (placement.scale * PERCENT).roundToInt(),
                turnDegrees = placement.rotationDegrees.roundToInt(),
                // As the clip's own placement, or as its keyframe at the playhead.
                onReset = { actions.setPlacement(clip.id, LayerPlacement()) },
                onDone = close,
                modifier = modifier,
                canReset = placement != LayerPlacement(),
            )
        }
        EditorTool.DURATION -> DurationPanel(
            clip = clip,
            defaultUs = state.defaultPhotoDurationUs,
            onDuration = { actions.setPhotoDuration(clip.id, it) },
            onDone = close,
            modifier = modifier,
        )
        // Crop opens over the whole workspace (VideoWorkspace), so the tools stay as they are.
        EditorTool.CROP -> ToolRow(state, clip, actions, modifier)
        // Video clips change colour on release: the preview is rebuilt with each step.
        EditorTool.ADJUST -> AdjustPanel(
            grade = clip.clip.grade,
            onPreview = {},
            onCommit = { actions.setClipGrade(clip.id, it) },
            onClose = close,
            modifier = modifier,
        )
        EditorTool.FILTERS -> FiltersPanel(
            state = state.looks.filtersFor(clip.clip.grade),
            onCommit = { actions.setClipGrade(clip.id, it) },
            onImport = actions::importLut,
            onSavePreset = actions::savePreset,
            onRenameLut = actions::renameLut,
            onDeleteLut = actions::deleteLut,
            onRenamePreset = actions::renamePreset,
            onDeletePreset = actions::deletePreset,
            onClose = close,
            modifier = modifier,
        )
        EditorTool.EFFECTS -> EffectsPanel(
            effects = clip.clip.effects,
            kinds = EffectKind.entries,
            onEffects = { actions.setEffects(clip.id, it) },
            onFull = actions::effectsFull,
            onDone = close,
            modifier = modifier,
        )
        // Shown above; photo tools a video project never opens (OpenPanel.isValidIn).
        EditorTool.RATIO, EditorTool.AUDIO, EditorTool.SOUNDS, EditorTool.RECORD, EditorTool.VOICEOVER, EditorTool.TEXT, EditorTool.CAPTIONS,
        EditorTool.TRANSITION, EditorTool.STICKERS, EditorTool.SHAPES, EditorTool.FRAMES, EditorTool.BACKGROUNDS, EditorTool.LAYERS, EditorTool.INFO,
        EditorTool.BORDER, EditorTool.CUT_OUT, EditorTool.RETOUCH, EditorTool.ERASE, EditorTool.UPSCALE, EditorTool.ENHANCE,
        ->
            ToolRow(state, clip, actions, modifier)
    }
}

@Composable
private fun ToolRow(state: EditorUiState, clip: ClipUi?, actions: EditorActions, modifier: Modifier) {
    val spacing = FrameflowTheme.spacing
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // Few tools spread across the width; more than fit scroll sideways.
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .widthIn(min = maxWidth)
                .padding(horizontal = spacing.sm, vertical = spacing.xs),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            for (tool in toolsFor(state.selection)) {
                // Reverse on a reversed clip is on: it puts the clip back.
                val on = tool == Tool.REVERSE && clip?.clip?.reversedFrom != null
                ToolItem(tool, enabled = tool.isEnabledIn(state), on = on) { use(tool, state.selectedClipId, clip, actions) }
            }
        }
    }
}

/** [selectedId] is what Duplicate and Delete act on: a main clip, a sound, a title or a caption cue. */
private fun use(tool: Tool, selectedId: String?, clip: ClipUi?, actions: EditorActions) {
    when (tool) {
        Tool.SPLIT -> actions.split()
        Tool.SCENES -> actions.findScenes()
        Tool.SPEED -> actions.openTool(EditorTool.SPEED)
        Tool.VOLUME -> actions.openTool(EditorTool.VOLUME)
        Tool.OPACITY -> actions.openTool(EditorTool.OPACITY)
        Tool.CHROMA_KEY -> actions.openTool(EditorTool.CHROMA_KEY)
        Tool.MASK -> actions.openTool(EditorTool.MASK)
        Tool.CUT_OUT -> clip?.let { actions.cutOutOverlay(it.id) }
        Tool.TRANSFORM -> actions.openTool(EditorTool.TRANSFORM)
        Tool.DURATION -> actions.openTool(EditorTool.DURATION)
        Tool.REPLACE -> actions.replaceClip()
        Tool.CROP -> actions.openTool(EditorTool.CROP)
        Tool.ADJUST -> actions.openTool(EditorTool.ADJUST)
        Tool.FILTERS -> actions.openTool(EditorTool.FILTERS)
        Tool.EFFECTS -> actions.openTool(EditorTool.EFFECTS)
        Tool.FREEZE -> actions.freeze()
        Tool.REVERSE -> actions.reverse()
        Tool.EXTRACT_AUDIO -> clip?.let { actions.extractAudio(it.id) }
        Tool.RATIO -> actions.openTool(EditorTool.RATIO)
        Tool.ADD -> actions.addMedia()
        Tool.OVERLAY -> actions.addOverlay()
        Tool.STICKERS -> actions.openTool(EditorTool.STICKERS)
        Tool.SHAPES -> actions.openTool(EditorTool.SHAPES)
        Tool.FRAMES -> actions.openTool(EditorTool.FRAMES)
        Tool.BACKGROUNDS -> actions.openTool(EditorTool.BACKGROUNDS)
        Tool.AUDIO -> actions.openTool(EditorTool.AUDIO)
        Tool.TEXT -> actions.addText()
        Tool.CAPTIONS -> actions.openTool(EditorTool.CAPTIONS)
        Tool.TEXT_EDIT -> openText(TextTab.EDIT, actions)
        Tool.FONT -> openText(TextTab.FONT, actions)
        Tool.STYLE -> openText(TextTab.STYLE, actions)
        Tool.ANIMATION -> openText(TextTab.ANIMATION, actions)
        Tool.DUPLICATE -> (selectedId ?: clip?.id)?.let(actions::duplicate)
        Tool.DELETE -> (selectedId ?: clip?.id)?.let(actions::removeClip)
        Tool.RELINK -> clip?.let { actions.relink(it.assetId, it.kind) }
    }
}

private fun openText(tab: TextTab, actions: EditorActions) {
    actions.openTool(EditorTool.TEXT)
    actions.setTextTab(tab)
}

/** A tool of the row; one that is [on] (Reverse on a reversed clip) is drawn in the accent and says so. */
@Composable
private fun ToolItem(tool: Tool, enabled: Boolean, on: Boolean = false, onClick: () -> Unit) {
    val onState = stringResource(R.string.editor_tool_state_on)
    ToolButton(
        icon = tool.icon,
        label = stringResource(tool.label),
        onClick = onClick,
        modifier = Modifier
            .testTag("tool_${tool.tag}")
            .then(if (on) Modifier.semantics { stateDescription = onState } else Modifier),
        enabled = enabled,
        on = on,
    )
}

/** An icon over its caption, as in the tool row. */
@Composable
internal fun ToolButton(
    icon: FfIcon,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    iconModifier: Modifier = Modifier,
    on: Boolean = false,
) {
    val colors = FrameflowTheme.colors
    val spacing = FrameflowTheme.spacing
    val tint = when {
        !enabled -> colors.textTertiary
        on -> colors.accent
        else -> colors.textPrimary
    }
    Column(
        modifier = modifier
            .widthIn(min = 64.dp)
            .clip(FrameflowTheme.shapes.small)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = spacing.xs, vertical = spacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        FfIconImage(icon, contentDescription = null, modifier = iconModifier.size(22.dp), tint = tint)
        Text(
            text = label,
            style = FrameflowTheme.typography.caption,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private const val PERCENT = 100

/** Where the clip sits at the playhead, held to the clip. */
private fun ClipUi.placementAtPlayhead(playheadUs: Long): LayerPlacement = clip.placementAt(playheadUs.coerceIn(startUs, clip.endUs), kind)
