package com.frameflow.studio.feature.settings

import android.content.res.Resources
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.component.FfDivider
import com.frameflow.studio.core.designsystem.component.FfSnackbarHost
import com.frameflow.studio.core.designsystem.component.FfTopBar
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme

/** Storage, bound to its [StorageViewModel]; results of clearing show as snackbars. */
@Composable
internal fun StorageScreen(viewModel: StorageViewModel, onBack: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val resources = LocalResources.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.effects.collect { effect ->
                snackbar.showSnackbar(storageMessage(effect, resources) { Formatter.formatShortFileSize(context, it) })
            }
        }
    }
    StorageContent(state = state, snackbar = snackbar, onBack = onBack, onClear = viewModel::clear)
}

/** What the app's own data takes, with the parts that can be cleared. Projects are managed in Projects. */
@Composable
internal fun StorageContent(
    state: StorageUiState,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onClear: (StorageBucket) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FrameflowTheme.colors
    val spacing = FrameflowTheme.spacing
    val context = LocalContext.current
    val usage = state.usage
    val unknown = stringResource(if (state.unmeasurable) R.string.storage_unknown else R.string.storage_measuring)
    fun size(bytes: Long?): String = bytes?.let { Formatter.formatShortFileSize(context, it) } ?: unknown

    // A cache of unknown size can still be cleared: that is how space comes back on a full disk.
    fun canClear(bytes: Long?): Boolean = state.clearing == null && (bytes?.let { it > 0 } ?: state.unmeasurable)

    Box(
        modifier
            .fillMaxSize()
            .background(colors.canvas)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
    ) {
        Column(Modifier.fillMaxSize()) {
            FfTopBar(title = stringResource(R.string.storage_title), onBack = onBack)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding()) {
                val total = when {
                    usage != null -> stringResource(R.string.storage_total, size(usage.totalBytes))
                    state.unmeasurable -> stringResource(R.string.storage_unmeasurable)
                    else -> null
                }
                if (total != null) {
                    Text(
                        text = total,
                        modifier = Modifier.padding(horizontal = spacing.screen, vertical = spacing.lg),
                        style = FrameflowTheme.typography.heading,
                        color = colors.textPrimary,
                    )
                }
                StorageRow(
                    title = stringResource(R.string.storage_projects),
                    summary = stringResource(R.string.storage_projects_summary),
                    size = size(usage?.projectBytes),
                )
                FfDivider(startInset = spacing.screen)
                // Projects use the built-in music, so it is measured but not cleared.
                StorageRow(
                    title = stringResource(R.string.storage_music),
                    summary = stringResource(R.string.storage_music_summary),
                    size = size(usage?.musicBytes),
                )
                FfDivider(startInset = spacing.screen)
                // Projects use the drawn pictures too, and saved templates are managed in Templates.
                StorageRow(
                    title = stringResource(R.string.storage_art),
                    summary = stringResource(R.string.storage_art_summary),
                    size = size(usage?.artBytes),
                )
                FfDivider(startInset = spacing.screen)
                StorageRow(
                    title = stringResource(R.string.storage_templates),
                    summary = stringResource(R.string.storage_templates_summary),
                    size = size(usage?.templateBytes),
                )
                FfDivider(startInset = spacing.screen)
                StorageRow(
                    title = stringResource(R.string.storage_thumbnails),
                    summary = stringResource(R.string.storage_thumbnails_summary),
                    size = size(usage?.thumbnailCacheBytes),
                    canClear = canClear(usage?.thumbnailCacheBytes),
                    clearing = state.clearing == StorageBucket.THUMBNAILS,
                    onClear = { onClear(StorageBucket.THUMBNAILS) },
                )
                FfDivider(startInset = spacing.screen)
                StorageRow(
                    title = stringResource(R.string.storage_analysis),
                    summary = stringResource(R.string.storage_analysis_summary),
                    size = size(usage?.analysisBytes),
                    canClear = canClear(usage?.analysisBytes),
                    clearing = state.clearing == StorageBucket.ANALYSIS,
                    onClear = { onClear(StorageBucket.ANALYSIS) },
                )
                FfDivider(startInset = spacing.screen)
                StorageRow(
                    title = stringResource(R.string.storage_ai_results),
                    summary = stringResource(R.string.storage_ai_results_summary),
                    size = size(usage?.aiResultsBytes),
                    canClear = canClear(usage?.aiResultsBytes),
                    clearing = state.clearing == StorageBucket.AI_RESULTS,
                    onClear = { onClear(StorageBucket.AI_RESULTS) },
                )
                FfDivider(startInset = spacing.screen)
                StorageRow(
                    title = stringResource(R.string.storage_temporary),
                    summary = stringResource(R.string.storage_temporary_summary),
                    size = size(usage?.tempBytes),
                    canClear = canClear(usage?.tempBytes),
                    clearing = state.clearing == StorageBucket.TEMPORARY,
                    onClear = { onClear(StorageBucket.TEMPORARY) },
                )
                Text(
                    text = stringResource(R.string.storage_media_note),
                    modifier = Modifier.padding(horizontal = spacing.screen, vertical = spacing.xl),
                    style = FrameflowTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
            }
        }
        FfSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars))
    }
}

/**
 * Name, what it holds and its size, read as one item; a Clear button, named after the row, when
 * [onClear] is given. While [clearing], the button says so.
 */
@Composable
private fun StorageRow(
    title: String,
    summary: String,
    size: String,
    canClear: Boolean = false,
    clearing: Boolean = false,
    onClear: (() -> Unit)? = null,
) {
    val colors = FrameflowTheme.colors
    val spacing = FrameflowTheme.spacing
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(start = spacing.screen, end = spacing.md, top = spacing.md, bottom = spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
            Text(title, style = FrameflowTheme.typography.body, color = colors.textPrimary)
            Text(summary, style = FrameflowTheme.typography.bodySmall, color = colors.textSecondary)
            Text(
                text = size,
                modifier = Modifier.padding(top = spacing.xs),
                style = FrameflowTheme.typography.numeric,
                color = colors.textPrimary,
            )
        }
        if (onClear != null) {
            val clearDescription = stringResource(if (clearing) R.string.storage_clearing_item else R.string.storage_clear_item, title)
            FfButton(
                text = stringResource(if (clearing) R.string.storage_clearing else R.string.storage_clear),
                onClick = onClear,
                modifier = Modifier.semantics { contentDescription = clearDescription },
                style = FfButtonStyle.Secondary,
                enabled = canClear,
                compact = true,
            )
        }
    }
}

/** The snackbar text for [effect]; [size] formats a byte count. */
internal fun storageMessage(effect: StorageEffect, resources: Resources, size: (Long) -> String): String = when (effect) {
    is StorageEffect.Cleared -> when {
        effect.freedBytes == null -> resources.getString(R.string.storage_cleared)
        effect.freedBytes > 0 -> resources.getString(R.string.storage_freed, size(effect.freedBytes))
        else -> resources.getString(R.string.storage_nothing_freed)
    }
    is StorageEffect.Failed -> resources.getString(
        when (effect.bucket) {
            StorageBucket.THUMBNAILS -> R.string.storage_clear_thumbnails_failed
            StorageBucket.TEMPORARY -> R.string.storage_clear_temporary_failed
            StorageBucket.ANALYSIS -> R.string.storage_clear_analysis_failed
            StorageBucket.AI_RESULTS -> R.string.storage_clear_ai_results_failed
        },
    )
}
