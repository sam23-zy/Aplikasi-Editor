package com.frameflow.studio.feature.aistudio

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.frameflow.studio.core.designsystem.component.FfChip
import com.frameflow.studio.core.designsystem.component.FfEmptyState
import com.frameflow.studio.core.designsystem.component.FfSectionHeader
import com.frameflow.studio.core.designsystem.component.FfTag
import com.frameflow.studio.core.designsystem.component.FfTagStyle
import com.frameflow.studio.core.designsystem.component.FfTopBar
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ai.AiFeatureId
import com.frameflow.studio.core.model.ai.AiFeatureState
import com.frameflow.studio.core.model.ai.AiFeatureStatus

/** Wide enough for the English status tags, so the legend's explanations line up. */
private val LEGEND_TAG_WIDTH = 140.dp

/** AI Studio, bound to its [AiStudioViewModel]; [opens], [onOpenFeature] and [onOpenAiProviders] as for [AiStudioContent]. */
@Composable
internal fun AiStudioScreen(
    viewModel: AiStudioViewModel,
    opens: Set<AiFeatureId>,
    onOpenFeature: (AiFeatureId) -> Unit,
    onOpenAiProviders: (AiFeatureId) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    AiStudioContent(
        state = state,
        opens = opens,
        onFilterChange = viewModel::setFilter,
        onOpenFeature = onOpenFeature,
        onOpenAiProviders = onOpenAiProviders,
    )
}

/**
 * Every planned AI feature with its honest status: what works, what is being built (and in
 * which phase), what is built but waits for an AI service, and what is built but cannot run on
 * this phone. An available feature in [opens] is tapped to use it, through [onOpenFeature]; a
 * feature that waits for a key is tapped to add one, through [onOpenAiProviders] with that
 * feature; no other row can be tapped.
 */
@Composable
internal fun AiStudioContent(
    state: AiStudioUiState,
    opens: Set<AiFeatureId>,
    onFilterChange: (AiFeatureStatus?) -> Unit,
    onOpenFeature: (AiFeatureId) -> Unit,
    onOpenAiProviders: (AiFeatureId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = FrameflowTheme.spacing
    Column(
        modifier
            .fillMaxSize()
            .background(FrameflowTheme.colors.canvas)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
    ) {
        FfTopBar(title = stringResource(R.string.ai_studio_title), large = true)
        if (!state.loaded) return@Column
        StatusFilters(state, onFilterChange, Modifier.padding(top = spacing.xs))
        val filter = state.filter
        if (state.groups.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                FfEmptyState(
                    icon = FfIcons.AiStudio,
                    title = stringResource(filter?.emptyTitle ?: R.string.ai_empty_all_title),
                    message = filter?.let { stringResource(it.emptyMessage) },
                    actionLabel = filter?.let { stringResource(R.string.ai_show_all) },
                    onAction = filter?.let { { onFilterChange(null) } },
                )
            }
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = spacing.xxl)) {
            item(key = "legend", contentType = "legend") { Legend(state.shownStatuses, Modifier.padding(top = spacing.lg)) }
            state.groups.forEach { group ->
                item(key = group.category.name, contentType = "header") {
                    FfSectionHeader(title = stringResource(group.category.title))
                }
                items(group.features, key = { it.id.name }, contentType = { "feature" }) { feature ->
                    val tap = when {
                        feature.status == AiFeatureStatus.AVAILABLE && feature.id in opens -> RowTap.Open { onOpenFeature(feature.id) }
                        feature.status == AiFeatureStatus.REQUIRES_API -> RowTap.AddKey { onOpenAiProviders(feature.id) }
                        else -> null
                    }
                    FeatureRow(feature, tap = tap)
                }
            }
        }
    }
}

@Composable
private fun StatusFilters(state: AiStudioUiState, onFilterChange: (AiFeatureStatus?) -> Unit, modifier: Modifier = Modifier) {
    val spacing = FrameflowTheme.spacing
    Row(
        modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = spacing.screen)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        FfChip(
            text = stringResource(R.string.ai_filter_all),
            selected = state.filter == null,
            onClick = { onFilterChange(null) },
            count = state.total,
        )
        state.shownStatuses.forEach { status ->
            FfChip(
                text = stringResource(status.label),
                selected = state.filter == status,
                onClick = { onFilterChange(status) },
                count = state.counts[status] ?: 0,
            )
        }
    }
}

/** What each status shown means, read as one line per status. */
@Composable
private fun Legend(statuses: List<AiFeatureStatus>, modifier: Modifier = Modifier) {
    val spacing = FrameflowTheme.spacing
    Column(
        modifier.fillMaxWidth().padding(horizontal = spacing.screen),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        statuses.forEach { status ->
            Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.Top) {
                Box(Modifier.widthIn(min = LEGEND_TAG_WIDTH)) {
                    FfTag(text = stringResource(status.label), style = status.tagStyle)
                }
                Text(
                    text = stringResource(status.meaning),
                    modifier = Modifier.weight(1f).padding(start = spacing.sm),
                    style = FrameflowTheme.typography.bodySmall,
                    color = FrameflowTheme.colors.textSecondary,
                )
            }
        }
    }
}

/** What tapping a feature row does: use the feature, or add the key it waits for. */
private sealed interface RowTap {
    val action: () -> Unit

    data class Open(override val action: () -> Unit) : RowTap

    data class AddKey(override val action: () -> Unit) : RowTap
}

/**
 * Icon, name, what it does, then its status and where it runs; read as one item. With [tap], the
 * row is a button, marked with a chevron, that uses the feature or opens Settings › AI providers.
 */
@Composable
private fun FeatureRow(feature: AiFeatureState, tap: RowTap?, modifier: Modifier = Modifier) {
    val colors = FrameflowTheme.colors
    val spacing = FrameflowTheme.spacing
    val available = feature.status == AiFeatureStatus.AVAILABLE
    val tapLabel = when (tap) {
        is RowTap.Open -> stringResource(R.string.ai_open)
        is RowTap.AddKey -> stringResource(R.string.ai_add_key)
        null -> null
    }
    Row(
        modifier
            .fillMaxWidth()
            .then(
                if (tap != null) {
                    Modifier.clickable(onClickLabel = tapLabel, role = Role.Button, onClick = tap.action)
                } else {
                    Modifier.semantics(mergeDescendants = true) {}
                },
            )
            .padding(horizontal = spacing.screen, vertical = spacing.md),
        horizontalArrangement = Arrangement.spacedBy(spacing.lg),
    ) {
        FfIconImage(
            icon = feature.id.icon,
            contentDescription = null,
            modifier = Modifier.padding(top = 1.dp).size(22.dp),
            tint = if (available) colors.textPrimary else colors.textTertiary,
        )
        Column(Modifier.weight(1f)) {
            Text(stringResource(feature.id.title), style = FrameflowTheme.typography.body, color = colors.textPrimary)
            Text(
                text = stringResource(feature.id.description),
                style = FrameflowTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
            Text(
                text = placeLine(feature),
                modifier = Modifier.padding(top = spacing.xs),
                style = FrameflowTheme.typography.caption,
                color = colors.textTertiary,
            )
            Row(Modifier.padding(top = spacing.sm), horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                FfTag(
                    text = if (feature.status == AiFeatureStatus.IN_DEVELOPMENT) {
                        stringResource(R.string.ai_status_in_development_phase, feature.id.targetPhase)
                    } else {
                        stringResource(feature.status.label)
                    },
                    style = feature.status.tagStyle,
                )
            }
        }
        if (tap != null) {
            FfIconImage(
                icon = FfIcons.ChevronRight,
                contentDescription = null,
                modifier = Modifier.align(Alignment.CenterVertically).size(20.dp),
                tint = colors.textTertiary,
            )
        }
    }
}

/** Where the feature runs; a feature waiting for a key also names the provider it needs. */
@Composable
private fun placeLine(feature: AiFeatureState): String {
    val place = stringResource(feature.place.label)
    val provider = feature.id.cloud?.provider?.displayName
    return if (feature.status == AiFeatureStatus.REQUIRES_API && provider != null) "$place · $provider" else place
}

/** The accent only for what works; quiet for the rest. */
private val AiFeatureStatus.tagStyle: FfTagStyle
    get() = when (this) {
        AiFeatureStatus.AVAILABLE -> FfTagStyle.Accent
        AiFeatureStatus.IN_DEVELOPMENT -> FfTagStyle.Muted
        AiFeatureStatus.REQUIRES_API -> FfTagStyle.Neutral
        AiFeatureStatus.NOT_ON_THIS_PHONE -> FfTagStyle.Outline
    }
