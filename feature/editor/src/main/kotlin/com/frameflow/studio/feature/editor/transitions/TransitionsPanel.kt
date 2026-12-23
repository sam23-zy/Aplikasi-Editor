package com.frameflow.studio.feature.editor.transitions

import androidx.annotation.StringRes
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.Transition
import com.frameflow.studio.core.model.TransitionKind
import com.frameflow.studio.feature.editor.EditorActions
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.SliderRow
import com.frameflow.studio.feature.editor.ToolPanel
import com.frameflow.studio.feature.editor.lengthLabel
import com.frameflow.studio.feature.editor.rememberPending
import kotlin.math.roundToLong

/** The Transition panel's boundary: the one before main clip [clipId]. */
data class TransitionPanelUi(
    /** The clip after the boundary: its transition in is the boundary's. */
    val clipId: String,
    /** The boundary's transition; null for a cut. */
    val current: Transition?,
    /** The longest transition the boundary holds: half of the shorter neighbour, at most 2 s. */
    val limitUs: Long,
    /** Applying [current] to every boundary would change one: Apply to all has something to do. */
    val canApplyToAll: Boolean,
)

/** What the panel offers, in its order: None (a cut), then every kind. */
internal val TransitionChoices: List<TransitionKind?> = listOf(null) + TransitionKind.entries

/** The name a kind goes by; null is None. */
@StringRes
internal fun transitionName(kind: TransitionKind?): Int = when (kind) {
    null -> R.string.editor_transition_none
    TransitionKind.DISSOLVE -> R.string.editor_transition_dissolve
    TransitionKind.DIP_BLACK -> R.string.editor_transition_dip_black
    TransitionKind.DIP_WHITE -> R.string.editor_transition_dip_white
    TransitionKind.SLIDE_LEFT -> R.string.editor_transition_slide_left
    TransitionKind.SLIDE_RIGHT -> R.string.editor_transition_slide_right
    TransitionKind.SLIDE_UP -> R.string.editor_transition_slide_up
    TransitionKind.SLIDE_DOWN -> R.string.editor_transition_slide_down
    TransitionKind.PUSH_LEFT -> R.string.editor_transition_push_left
    TransitionKind.PUSH_RIGHT -> R.string.editor_transition_push_right
    TransitionKind.PUSH_UP -> R.string.editor_transition_push_up
    TransitionKind.PUSH_DOWN -> R.string.editor_transition_push_down
    TransitionKind.ZOOM_IN -> R.string.editor_transition_zoom_in
    TransitionKind.ZOOM_OUT -> R.string.editor_transition_zoom_out
    TransitionKind.SPIN -> R.string.editor_transition_spin
    TransitionKind.WIPE_LEFT -> R.string.editor_transition_wipe_left
    TransitionKind.WIPE_RIGHT -> R.string.editor_transition_wipe_right
    TransitionKind.WIPE_UP -> R.string.editor_transition_wipe_up
    TransitionKind.WIPE_DOWN -> R.string.editor_transition_wipe_down
    TransitionKind.CIRCLE -> R.string.editor_transition_circle
    TransitionKind.BLUR -> R.string.editor_transition_blur
    TransitionKind.GLITCH -> R.string.editor_transition_glitch
}

/** Lengths the slider stops at. */
private const val LENGTH_STEP_US = 100_000L

/** The tiles come in two rows that scroll sideways together. */
private const val GRID_ROWS = 2

private val TileWidth = 64.dp
private val GlyphWidth = 56.dp
private val GlyphHeight = 36.dp

/**
 * The transition at a boundary between main clips: None or one of the kinds, its length up to what
 * the boundary holds, and Apply to all. Choosing a kind, or letting go of a new length, plays the
 * preview through the boundary so the choice can be seen.
 */
@Composable
internal fun TransitionsPanel(panel: TransitionPanelUi, actions: EditorActions, modifier: Modifier = Modifier) {
    val clipId = panel.clipId
    val choose: (Transition?) -> Unit = { transition ->
        actions.setTransition(clipId, transition)
        if (transition != null) actions.previewTransition(clipId)
    }
    ToolPanel(title = stringResource(R.string.editor_tool_transition), onDone = { actions.openTool(null) }, modifier = modifier) {
        // Another kind keeps the length already chosen; a first one starts at the default.
        KindGrid(
            selected = panel.current?.kind,
            onChoose = { kind -> choose(kind?.let { Transition(it, panel.current?.durationUs ?: Transition.DEFAULT_US) }) },
        )
        LengthSlider(panel, onLength = { us -> panel.current?.let { choose(it.copy(durationUs = us)) } })
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.editor_transition_limit, lengthLabel(panel.limitUs)),
                modifier = Modifier.weight(1f),
                style = FrameflowTheme.typography.bodySmall,
                color = FrameflowTheme.colors.textSecondary,
            )
            FfButton(
                text = stringResource(R.string.editor_transition_apply_all),
                onClick = { actions.applyTransitionToAll(panel.current) },
                modifier = Modifier.testTag("transitions_apply_all"),
                style = FfButtonStyle.Secondary,
                enabled = panel.canApplyToAll,
                compact = true,
            )
        }
    }
}

/** None and the kinds, as tiles with a pictogram and a name, two rows high, scrolling sideways. */
@Composable
private fun KindGrid(selected: TransitionKind?, onChoose: (TransitionKind?) -> Unit) {
    val spacing = FrameflowTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .selectableGroup()
            .testTag("transitions_grid"),
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        for (column in TransitionChoices.chunked(GRID_ROWS)) {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                for (kind in column) KindTile(kind, selected = kind == selected, onClick = { onChoose(kind) })
            }
        }
    }
}

@Composable
private fun KindTile(kind: TransitionKind?, selected: Boolean, onClick: () -> Unit) {
    val colors = FrameflowTheme.colors
    val shape = FrameflowTheme.shapes.small
    Column(
        modifier = Modifier
            .width(TileWidth)
            .testTag("transition_${kind?.name ?: "NONE"}")
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.xs),
    ) {
        Box(
            Modifier
                .size(GlyphWidth, GlyphHeight)
                .clip(shape)
                .then(if (selected) Modifier.border(2.dp, colors.accent, shape) else Modifier),
        ) {
            TransitionGlyph(kind, Modifier.matchParentSize())
        }
        Text(
            text = stringResource(transitionName(kind)),
            style = FrameflowTheme.typography.caption,
            color = if (selected) colors.textPrimary else colors.textSecondary,
            textAlign = TextAlign.Center,
            maxLines = 2,
            minLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The length, from 0.1 s to what the boundary holds; a cut has none to set. */
@Composable
private fun LengthSlider(panel: TransitionPanelUi, onLength: (Long) -> Unit) {
    val limitUs = panel.limitUs.coerceAtLeast(Transition.MIN_US)
    val committed = panel.current?.durationUs ?: Transition.DEFAULT_US.coerceAtMost(limitUs)
    var pending by rememberPending(panel.clipId, committed)
    val shownUs = pending ?: committed
    val canSet = panel.current != null && limitUs > Transition.MIN_US
    val fromSeconds = Transition.MIN_US / 1e6f
    // A boundary that holds only the shortest length still draws a slider, held at its start.
    val toSeconds = if (canSet) limitUs / 1e6f else fromSeconds + LENGTH_STEP_US / 1e6f
    SliderRow(
        value = shownUs / 1e6f,
        onValueChange = { pending = lengthAt(it, limitUs) },
        onValueChangeFinished = { pending?.let(onLength) },
        label = stringResource(R.string.editor_tool_duration),
        valueText = lengthLabel(shownUs),
        valueRange = fromSeconds..toSeconds,
        enabled = canSet,
    )
}

/** The length at [seconds] on the slider: in steps of 0.1 s, the end being the limit itself. */
internal fun lengthAt(seconds: Float, limitUs: Long): Long {
    val us = (seconds * 1e6).roundToLong()
    if (us >= limitUs) return limitUs
    return ((us + LENGTH_STEP_US / 2) / LENGTH_STEP_US * LENGTH_STEP_US).coerceIn(Transition.MIN_US, limitUs)
}
