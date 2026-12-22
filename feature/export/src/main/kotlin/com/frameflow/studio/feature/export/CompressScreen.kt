package com.frameflow.studio.feature.export

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfChip
import com.frameflow.studio.core.designsystem.component.FfEmptyState
import com.frameflow.studio.core.designsystem.component.FfSectionHeader
import com.frameflow.studio.core.designsystem.component.FfSnackbarHost
import com.frameflow.studio.core.designsystem.component.FfSpinner
import com.frameflow.studio.core.designsystem.component.FfTopBar
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.export.ExportFailure
import com.frameflow.studio.core.model.ExportQuality
import com.frameflow.studio.core.model.TimeFormat
import kotlinx.coroutines.launch

/** The Compress screen of one video, bound to its [CompressViewModel]. */
@Composable
internal fun CompressScreen(viewModel: CompressViewModel, onBack: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    val start = rememberExportStart(
        onStart = viewModel::compress,
        onStorageRefused = { scope.launch { snackbar.showSnackbar(resources.getString(R.string.export_storage_needed)) } },
    )
    CompressContent(state = state, actions = viewModel, onCompress = start, onBack = onBack, snackbar = snackbar)
}

/**
 * The video and the choices for its smaller copy, or the export instead of them: its progress,
 * where it was saved, or why it failed. [onCompress] starts it, after Android's permissions.
 */
@Composable
internal fun CompressContent(
    state: CompressUiState,
    actions: CompressActions,
    onCompress: () -> Unit,
    onBack: () -> Unit,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(FrameflowTheme.colors.canvas),
    ) {
        Column(Modifier.fillMaxSize()) {
            FfTopBar(title = stringResource(R.string.compress_title), onBack = onBack)
            val body = Modifier
                .weight(1f)
                .fillMaxWidth()
            when (val export = state.export) {
                is ExportState.Running -> ExportRunning(export, onCancel = actions::cancel, modifier = body)
                is ExportState.Done -> ExportDone(export, snackbar, modifier = body)
                is ExportState.Failed -> ExportFailed(export.reason, onRetry = actions::retry, modifier = body)
                ExportState.Idle -> CompressSheet(state, actions, onCompress, onBack, modifier = body)
            }
        }
        FfSnackbarHost(
            snackbar,
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding(),
        )
    }
}

@Composable
private fun CompressSheet(state: CompressUiState, actions: CompressActions, onCompress: () -> Unit, onBack: () -> Unit, modifier: Modifier) {
    val back = stringResource(R.string.compress_back)
    when (state.status) {
        CompressUiState.Status.LOADING -> Box(modifier, contentAlignment = Alignment.Center) { FfSpinner() }
        CompressUiState.Status.UNREADABLE -> FfEmptyState(
            icon = FfIcons.Warning,
            title = stringResource(R.string.compress_unreadable),
            message = stringResource(R.string.compress_unreadable_message),
            modifier = modifier,
            actionLabel = back,
            onAction = onBack,
        )
        CompressUiState.Status.TOO_SMALL -> FfEmptyState(
            icon = FfIcons.Compress,
            title = stringResource(R.string.compress_too_small),
            message = stringResource(R.string.compress_too_small_message),
            modifier = modifier,
            actionLabel = back,
            onAction = onBack,
        )
        CompressUiState.Status.NO_ENCODER -> FfEmptyState(
            icon = FfIcons.Warning,
            title = stringResource(R.string.compress_cannot),
            message = stringResource(ExportFailure.Reason.ENCODER.text),
            modifier = modifier,
            actionLabel = back,
            onAction = onBack,
        )
        CompressUiState.Status.READY -> {
            val video = state.video ?: return
            val options = state.options ?: return
            Column(modifier) {
                Column(
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                ) {
                    VideoFacts(video)
                    Choices(video, options, actions)
                }
                FfButton(
                    text = stringResource(R.string.compress_start),
                    onClick = onCompress,
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = FrameflowTheme.spacing.screen, vertical = FrameflowTheme.spacing.md),
                    icon = FfIcons.Compress,
                )
            }
        }
    }
}

/** The video's name, then its frame, length, size and bitrate on one line: "1280 × 720 · 1:00 · 120 MB · 16.0 Mbit/s". */
@Composable
private fun VideoFacts(video: SourceVideo) {
    val context = LocalContext.current
    val bitrate = stringResource(R.string.export_bitrate, video.bitrate / BITS_PER_MEGABIT)
    val facts = buildList {
        add("${video.width} × ${video.height}")
        add(TimeFormat.duration(video.durationUs))
        if (video.sizeBytes > 0) add(Formatter.formatShortFileSize(context, video.sizeBytes))
        if (video.bitrate > 0) add(bitrate)
    }
    val spacing = FrameflowTheme.spacing
    Text(
        text = video.name,
        modifier = Modifier.padding(horizontal = spacing.screen),
        style = FrameflowTheme.typography.bodyStrong,
        color = FrameflowTheme.colors.textPrimary,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
    Text(
        text = facts.joinToString(" · "),
        modifier = Modifier.padding(horizontal = spacing.screen, vertical = spacing.xs),
        style = FrameflowTheme.typography.bodySmall,
        color = FrameflowTheme.colors.textSecondary,
    )
}

@Composable
private fun Choices(video: SourceVideo, options: CompressOptions, actions: CompressActions) {
    val choice = options.choice
    ChoiceGroup(stringResource(R.string.export_resolution)) {
        options.resolutions.forEach { resolution ->
            FfChip(text = "${resolution.shortSidePx}p", selected = resolution == choice.resolution, onClick = { actions.selectResolution(resolution) })
        }
    }
    ChoiceGroup(stringResource(R.string.export_codec)) {
        options.codecs.forEach { codec ->
            FfChip(text = codec.label, selected = codec == choice.codec, onClick = { actions.selectCodec(codec) })
        }
    }
    FfSectionHeader(stringResource(R.string.export_quality))
    ExportQuality.entries.forEach { quality ->
        QualityRow(
            name = stringResource(quality.label),
            bitrate = stringResource(R.string.export_bitrate, (options.bitrates[quality] ?: 0) / BITS_PER_MEGABIT),
            selected = quality == choice.quality,
            onClick = { actions.selectQuality(quality) },
        )
    }
    val context = LocalContext.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = FrameflowTheme.spacing.screen, vertical = FrameflowTheme.spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.compress_new_size),
            modifier = Modifier.weight(1f),
            style = FrameflowTheme.typography.body,
            color = FrameflowTheme.colors.textSecondary,
        )
        val estimate = Formatter.formatShortFileSize(context, options.estimatedBytes)
        Text(
            text = if (video.sizeBytes > 0) {
                stringResource(R.string.compress_estimate, estimate, Formatter.formatShortFileSize(context, video.sizeBytes))
            } else {
                stringResource(R.string.compress_estimate_alone, estimate)
            },
            style = FrameflowTheme.typography.bodyStrong,
            color = FrameflowTheme.colors.textPrimary,
        )
    }
}
