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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.icon.FfIcon
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.feature.editor.color.AdjustPanel
import com.frameflow.studio.feature.editor.color.FiltersPanel

/** A tool in the row under the timeline; its test tag is `tool_<tag>`. */
internal enum class Tool(val tag: String, val icon: FfIcon, @StringRes val label: Int) {
    SPLIT("split", FfIcons.Split, R.string.editor_tool_split),
    SPEED("speed", FfIcons.Speed, R.string.editor_tool_speed),
    VOLUME("volume", FfIcons.VolumeOn, R.string.editor_tool_volume),
    DURATION("duration", FfIcons.Timer, R.string.editor_tool_duration),
    CROP("crop", FfIcons.Crop, R.string.editor_tool_crop),
    ADJUST("adjust", FfIcons.Adjust, R.string.editor_tool_adjust),
    FILTERS("filters", FfIcons.Filters, R.string.editor_tool_filters),
    DUPLICATE("duplicate", FfIcons.Duplicate, R.string.editor_tool_duplicate),
    DELETE("delete", FfIcons.Delete, R.string.editor_tool_delete),
    RELINK("relink", FfIcons.Link, R.string.editor_relink),
    ADD("add", FfIcons.Add, R.string.editor_add_media),
    RATIO("ratio", FfIcons.AspectRatio, R.string.editor_tool_ratio),
}

/**
 * The tools for [clip]: photos get Duration where videos get Speed and Volume, a video without
 * sound gets no Volume, an offline clip can only be relinked or deleted, and with nothing
 * selected Split cuts the clip under the playhead.
 */
internal fun toolsFor(clip: ClipUi?): List<Tool> = when {
    clip == null -> listOf(Tool.SPLIT, Tool.ADD, Tool.RATIO)
    clip.offline -> listOf(Tool.RELINK, Tool.DELETE)
    clip.kind == MediaKind.IMAGE -> listOf(Tool.SPLIT, Tool.DURATION, Tool.CROP, Tool.ADJUST, Tool.FILTERS, Tool.DUPLICATE, Tool.DELETE)
    clip.hasSound -> listOf(Tool.SPLIT, Tool.SPEED, Tool.VOLUME, Tool.CROP, Tool.ADJUST, Tool.FILTERS, Tool.DUPLICATE, Tool.DELETE)
    else -> listOf(Tool.SPLIT, Tool.SPEED, Tool.CROP, Tool.ADJUST, Tool.FILTERS, Tool.DUPLICATE, Tool.DELETE)
}

/** The tool row for what is selected, or the open tool's panel in its place. */
@Composable
internal fun EditorTools(state: EditorUiState, actions: EditorActions, modifier: Modifier = Modifier) {
    val clip = state.selectedClip
    val close = { actions.openTool(null) }
    val tool = state.tool
    if (tool == EditorTool.RATIO) {
        RatioPanel(state.aspect, originalAspect(state.clips), onRatio = actions::setAspect, onDone = close, modifier = modifier)
        return
    }
    if (tool == null || clip == null) {
        ToolRow(state, clip, actions, modifier)
        return
    }
    when (tool) {
        EditorTool.SPEED -> SpeedPanel(clip, onSpeed = { actions.setSpeed(clip.id, it) }, onDone = close, modifier = modifier)
        EditorTool.VOLUME -> VolumePanel(clip, onVolume = { actions.setVolume(clip.id, it) }, onDone = close, modifier = modifier)
        EditorTool.DURATION -> DurationPanel(
            clip = clip,
            defaultUs = state.defaultPhotoDurationUs,
            onDuration = { actions.setPhotoDuration(clip.id, it) },
            onDone = close,
            modifier = modifier,
        )
        // Crop opens over the whole workspace (VideoWorkspace), so the tools stay as they are.
        EditorTool.CROP -> ToolRow(state, clip, actions, modifier)
        EditorTool.RATIO -> Unit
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
        // Photo tools; a video project never opens them (OpenPanel.isValidIn).
        EditorTool.LAYERS, EditorTool.INFO -> ToolRow(state, clip, actions, modifier)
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
            for (tool in toolsFor(clip)) {
                ToolItem(tool, enabled = tool != Tool.SPLIT || state.canSplit) { use(tool, clip, actions) }
            }
        }
    }
}

private fun use(tool: Tool, clip: ClipUi?, actions: EditorActions) {
    when (tool) {
        Tool.SPLIT -> actions.split()
        Tool.SPEED -> actions.openTool(EditorTool.SPEED)
        Tool.VOLUME -> actions.openTool(EditorTool.VOLUME)
        Tool.DURATION -> actions.openTool(EditorTool.DURATION)
        Tool.CROP -> actions.openTool(EditorTool.CROP)
        Tool.ADJUST -> actions.openTool(EditorTool.ADJUST)
        Tool.FILTERS -> actions.openTool(EditorTool.FILTERS)
        Tool.RATIO -> actions.openTool(EditorTool.RATIO)
        Tool.ADD -> actions.addMedia()
        Tool.DUPLICATE -> clip?.let { actions.duplicate(it.id) }
        Tool.DELETE -> clip?.let { actions.removeClip(it.id) }
        Tool.RELINK -> clip?.let { actions.relink(it.assetId, it.kind) }
    }
}

@Composable
private fun ToolItem(tool: Tool, enabled: Boolean, onClick: () -> Unit) {
    ToolButton(
        icon = tool.icon,
        label = stringResource(tool.label),
        onClick = onClick,
        modifier = Modifier.testTag("tool_${tool.tag}"),
        enabled = enabled,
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
) {
    val colors = FrameflowTheme.colors
    val spacing = FrameflowTheme.spacing
    val tint = if (enabled) colors.textPrimary else colors.textTertiary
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
