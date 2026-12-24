package com.frameflow.studio.feature.editor.effects

import androidx.annotation.PluralsRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.EffectChoice
import com.frameflow.studio.core.model.EffectKind
import com.frameflow.studio.core.model.MAX_EFFECTS
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.ToolPanel
import com.frameflow.studio.feature.editor.overlay.PercentSlider

/**
 * A tile for each of [kinds].
 * - Tapping a tile that is not applied adds it and selects it; tapping an applied one selects
 *   it; tapping the selected one removes it.
 * - A fourth goes to [onFull] instead.
 * - The selected one's intensity slider commits on release.
 * - Applied tiles show their order, 1–3.
 *
 * The selected effect is the one last tapped while it is applied, otherwise the last applied, so the
 * slider always has one while any is on; with none, the panel says how many may be on ([limit]).
 * Reset takes them all off.
 */
@Composable
internal fun EffectsPanel(
    effects: List<EffectChoice>,
    kinds: List<EffectKind>,
    onEffects: (List<EffectChoice>) -> Unit,
    onFull: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    @PluralsRes limit: Int = R.plurals.editor_message_effects_full,
) {
    var chosen by remember { mutableStateOf<EffectKind?>(null) }
    val selected = effects.firstOrNull { it.kind == chosen } ?: effects.lastOrNull()
    val tap: (EffectKind) -> Unit = { kind ->
        when {
            kind == selected?.kind -> {
                chosen = null
                onEffects(effects.filterNot { it.kind == kind })
            }
            effects.any { it.kind == kind } -> chosen = kind
            effects.size >= MAX_EFFECTS -> onFull()
            else -> {
                chosen = kind
                onEffects(effects + EffectChoice(kind))
            }
        }
    }
    ToolPanel(
        title = stringResource(R.string.editor_tool_effects),
        onDone = onDone,
        modifier = modifier,
        onReset = {
            chosen = null
            onEffects(emptyList())
        },
        canReset = effects.isNotEmpty(),
    ) {
        KindGrid(kinds, effects, selected?.kind, tap)
        Box(Modifier.fillMaxWidth().heightIn(min = SliderHeight), contentAlignment = Alignment.CenterStart) {
            if (selected != null) {
                PercentSlider(
                    label = stringResource(R.string.editor_effect_intensity),
                    share = selected.intensity,
                    key = "effect_${selected.kind.name}",
                    onCommit = { share -> onEffects(effects.map { if (it.kind == selected.kind) it.copy(intensity = share) else it }) },
                )
            } else {
                Text(
                    text = pluralStringResource(limit, MAX_EFFECTS, MAX_EFFECTS),
                    style = FrameflowTheme.typography.bodySmall,
                    color = FrameflowTheme.colors.textSecondary,
                )
            }
        }
    }
}

/** The tiles, two rows high, scrolling sideways. */
@Composable
private fun KindGrid(kinds: List<EffectKind>, effects: List<EffectChoice>, selected: EffectKind?, onTap: (EffectKind) -> Unit) {
    val spacing = FrameflowTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .testTag("effects_grid"),
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        for (column in kinds.chunked(GRID_ROWS)) {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                for (kind in column) {
                    val order = effects.indexOfFirst { it.kind == kind }.takeIf { it >= 0 }?.plus(1)
                    EffectTile(kind, order, selected = kind == selected, onClick = { onTap(kind) })
                }
            }
        }
    }
}

/** An effect's picture and name; applied, its place in the order; selected, an accent frame. */
@Composable
private fun EffectTile(kind: EffectKind, order: Int?, selected: Boolean, onClick: () -> Unit) {
    val colors = FrameflowTheme.colors
    val shape = FrameflowTheme.shapes.small
    Column(
        modifier = Modifier
            .width(TileWidth)
            .testTag("effect_${kind.name}")
            .selectable(selected = selected, role = Role.Button, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.xs),
    ) {
        Box(Modifier.size(GlyphWidth, GlyphHeight)) {
            EffectGlyph(
                kind,
                Modifier
                    .matchParentSize()
                    .clip(shape)
                    .then(if (selected) Modifier.border(2.dp, colors.accent, shape) else Modifier),
            )
            if (order != null) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(3.dp)
                        .height(BadgeSize)
                        .widthIn(min = BadgeSize)
                        .background(colors.accent, CircleShape)
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = order.toString(),
                        modifier = Modifier.testTag("effect_order_${kind.name}"),
                        style = FrameflowTheme.typography.numeric,
                        color = colors.onAccent,
                    )
                }
            }
        }
        Text(
            text = stringResource(kind.label()),
            style = FrameflowTheme.typography.caption,
            color = if (selected || order != null) colors.textPrimary else colors.textSecondary,
            textAlign = TextAlign.Center,
            maxLines = 2,
            minLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The tiles come in two rows that scroll sideways together. */
private const val GRID_ROWS = 2

private val TileWidth = 64.dp
private val GlyphWidth = 56.dp
private val GlyphHeight = 36.dp
private val BadgeSize = 16.dp

/** The intensity slider's height, kept by its hint while no effect is on, so the panel does not jump. */
private val SliderHeight = 48.dp
