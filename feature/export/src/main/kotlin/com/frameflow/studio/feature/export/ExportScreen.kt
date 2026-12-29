package com.frameflow.studio.feature.export

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.component.FfChip
import com.frameflow.studio.core.designsystem.component.FfEmptyState
import com.frameflow.studio.core.designsystem.component.FfLinearProgress
import com.frameflow.studio.core.designsystem.component.FfSectionHeader
import com.frameflow.studio.core.designsystem.component.FfSlider
import com.frameflow.studio.core.designsystem.component.FfSnackbarHost
import com.frameflow.studio.core.designsystem.component.FfSpinner
import com.frameflow.studio.core.designsystem.component.FfTopBar
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.export.ExportFailure
import com.frameflow.studio.core.media.photo.PhotoSizeOption
import com.frameflow.studio.core.model.ExportQuality
import com.frameflow.studio.core.model.PhotoFormat
import com.frameflow.studio.core.model.VideoCodec
import com.frameflow.studio.core.ui.TestTags
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** The Export screen of a project, bound to its [ExportViewModel]. */
@Composable
internal fun ExportScreen(viewModel: ExportViewModel, onBack: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    val start = rememberExportStart(
        onStart = viewModel::export,
        onStorageRefused = { scope.launch { snackbar.showSnackbar(resources.getString(R.string.export_storage_needed)) } },
    )
    ExportContent(state = state, actions = viewModel, onExport = start, onBack = onBack, snackbar = snackbar)
}

/**
 * The choices, or the export instead of them: its progress, where it was saved, or why it failed.
 * [onExport] starts it, after Android's permissions.
 */
@Composable
internal fun ExportContent(
    state: ExportUiState,
    actions: ExportActions,
    onExport: () -> Unit,
    onBack: () -> Unit,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(FrameflowTheme.colors.canvas),
    ) {
        Column(Modifier.fillMaxSize()) {
            FfTopBar(title = stringResource(R.string.export_title), onBack = onBack)
            val body = Modifier
                .weight(1f)
                .fillMaxWidth()
            when (val export = state.export) {
                is ExportState.Running -> ExportRunning(export, onCancel = actions::cancel, modifier = body)
                is ExportState.Done -> ExportDone(export, snackbar, modifier = body)
                is ExportState.Failed -> ExportFailed(export.reason, onRetry = actions::retry, modifier = body)
                ExportState.Idle -> Sheet(state, actions, onExport, modifier = body)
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

/**
 * What Export asks Android for before it starts: storage on Android 8 and 9, where saving into the
 * gallery needs it ([onStorageRefused] instead of starting when refused); then notifications on
 * Android 13 and later, for the progress outside the app ([onStart] either way). Android itself
 * stops asking once the person has said no twice.
 */
@Composable
internal fun rememberExportStart(onStart: () -> Unit, onStorageRefused: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val start by rememberUpdatedState(onStart)
    val refused by rememberUpdatedState(onStorageRefused)
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { start() }
    val startWithNotifications = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !context.has(Manifest.permission.POST_NOTIFICATIONS)) {
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            start()
        }
    }
    val storage = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startWithNotifications() else refused()
    }
    return {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P && !context.has(Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
            storage.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            startWithNotifications()
        }
    }
}

private fun Context.has(permission: String): Boolean =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

@Composable
private fun Sheet(state: ExportUiState, actions: ExportActions, onExport: () -> Unit, modifier: Modifier) {
    when (state.status) {
        ExportUiState.Status.LOADING -> Box(modifier, contentAlignment = Alignment.Center) { FfSpinner() }
        ExportUiState.Status.NOTHING_TO_EXPORT -> FfEmptyState(
            icon = FfIcons.Export,
            title = stringResource(R.string.export_nothing),
            message = stringResource(R.string.export_nothing_message),
            modifier = modifier,
        )
        ExportUiState.Status.UNREADABLE -> Cannot(ExportFailure.Reason.MEDIA_MISSING, modifier)
        ExportUiState.Status.NO_ENCODER -> Cannot(ExportFailure.Reason.ENCODER, modifier)
        ExportUiState.Status.READY -> Column(modifier) {
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = state.title,
                    modifier = Modifier.padding(horizontal = FrameflowTheme.spacing.screen),
                    style = FrameflowTheme.typography.bodySmall,
                    color = FrameflowTheme.colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (state.offlineItems > 0) OfflineNote(state.offlineItems)
                state.video?.let { VideoSheet(it, actions) }
                state.photo?.let { PhotoSheet(it, actions) }
            }
            FfButton(
                text = stringResource(R.string.export_start),
                onClick = onExport,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = FrameflowTheme.spacing.screen, vertical = FrameflowTheme.spacing.md)
                    .testTag(TestTags.EXPORT_START),
                icon = FfIcons.Export,
            )
        }
    }
}

/** Media that cannot be read is exported as black and silence, so everything after it keeps its time. */
@Composable
private fun OfflineNote(count: Int) {
    Row(
        modifier = Modifier.padding(horizontal = FrameflowTheme.spacing.screen, vertical = FrameflowTheme.spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.sm),
        verticalAlignment = Alignment.Top,
    ) {
        FfIconImage(FfIcons.Warning, contentDescription = null, modifier = Modifier.size(18.dp), tint = FrameflowTheme.colors.textSecondary)
        Text(
            text = pluralStringResource(R.plurals.export_offline_items, count, count),
            style = FrameflowTheme.typography.bodySmall,
            color = FrameflowTheme.colors.textSecondary,
        )
    }
}

@Composable
private fun Cannot(reason: ExportFailure.Reason, modifier: Modifier) {
    FfEmptyState(
        icon = FfIcons.Warning,
        title = stringResource(R.string.export_cannot),
        message = stringResource(reason.text),
        modifier = modifier,
    )
}

@Composable
private fun VideoSheet(video: VideoOptions, actions: ExportActions) {
    val choice = video.choice
    ChoiceGroup(stringResource(R.string.export_resolution)) {
        video.resolutions.forEach { resolution ->
            FfChip(text = "${resolution.shortSidePx}p", selected = resolution == choice.resolution, onClick = { actions.selectResolution(resolution) })
        }
    }
    ChoiceGroup(stringResource(R.string.export_frame_rate), note = stringResource(R.string.export_frame_rate_note)) {
        video.frameRates.forEach { rate ->
            FfChip(text = stringResource(R.string.export_fps, rate), selected = rate == choice.frameRate, onClick = { actions.selectFrameRate(rate) })
        }
    }
    ChoiceGroup(stringResource(R.string.export_codec)) {
        video.codecs.forEach { codec ->
            FfChip(text = codec.label, selected = codec == choice.codec, onClick = { actions.selectCodec(codec) })
        }
    }
    FfSectionHeader(stringResource(R.string.export_quality))
    ExportQuality.entries.forEach { quality ->
        QualityRow(
            name = stringResource(quality.label),
            bitrate = stringResource(R.string.export_bitrate, (video.bitrates[quality] ?: 0) / BITS_PER_MEGABIT),
            selected = quality == choice.quality,
            onClick = { actions.selectQuality(quality) },
        )
    }
    if (video.audioKbps.isNotEmpty()) {
        ChoiceGroup(stringResource(R.string.export_audio)) {
            video.audioKbps.forEach { kbps ->
                FfChip(text = stringResource(R.string.export_audio_kbps, kbps), selected = kbps == choice.audioKbps, onClick = { actions.selectAudio(kbps) })
            }
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = FrameflowTheme.spacing.screen, vertical = FrameflowTheme.spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.export_estimated_size),
            modifier = Modifier.weight(1f),
            style = FrameflowTheme.typography.body,
            color = FrameflowTheme.colors.textSecondary,
        )
        Text(
            text = Formatter.formatShortFileSize(LocalContext.current, video.estimatedBytes),
            style = FrameflowTheme.typography.bodyStrong,
            color = FrameflowTheme.colors.textPrimary,
        )
    }
}

@Composable
private fun PhotoSheet(photo: PhotoOptions, actions: ExportActions) {
    val note = if (photo.transparent && photo.format == PhotoFormat.JPEG) stringResource(R.string.export_jpeg_no_transparency) else null
    ChoiceGroup(stringResource(R.string.export_format), note = note) {
        PhotoFormat.entries.forEach { format ->
            FfChip(text = format.label, selected = format == photo.format, onClick = { actions.selectPhotoFormat(format) })
        }
    }
    if (photo.format != PhotoFormat.PNG) {
        FfSectionHeader(stringResource(R.string.export_quality))
        FfSlider(
            value = photo.quality.toFloat(),
            onValueChange = { actions.setPhotoQuality(it.roundToInt()) },
            contentDescription = stringResource(R.string.export_quality),
            modifier = Modifier.padding(horizontal = FrameflowTheme.spacing.screen),
            valueText = photo.quality.toString(),
            valueRange = MIN_QUALITY..MAX_QUALITY,
        )
    }
    ChoiceGroup(stringResource(R.string.export_size)) {
        photo.sizes.forEach { option ->
            FfChip(text = sizeLabel(option), selected = option == photo.size, onClick = { actions.selectPhotoSize(option) })
        }
    }
    Spacer(Modifier.size(FrameflowTheme.spacing.lg))
}

@Composable
private fun sizeLabel(option: PhotoSizeOption): String {
    val width = option.size.width
    val height = option.size.height
    return when (option.kind) {
        PhotoSizeOption.Kind.ORIGINAL -> stringResource(R.string.export_size_original, width, height)
        PhotoSizeOption.Kind.LARGEST -> stringResource(R.string.export_size_largest, width, height)
        PhotoSizeOption.Kind.LONG_SIDE -> stringResource(R.string.export_size_long_side, max(width, height), width, height)
    }
}

/** A titled row of chips that wraps; [note] under it in small type. */
@Composable
internal fun ChoiceGroup(title: String, note: String? = null, content: @Composable FlowRowScope.() -> Unit) {
    val spacing = FrameflowTheme.spacing
    FfSectionHeader(title)
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.screen),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
        content = content,
    )
    if (note != null) {
        Text(
            text = note,
            modifier = Modifier.padding(horizontal = spacing.screen, vertical = spacing.xs),
            style = FrameflowTheme.typography.caption,
            color = FrameflowTheme.colors.textTertiary,
        )
    }
}

/** One quality, with its bitrate, picked like a radio button. */
@Composable
internal fun QualityRow(name: String, bitrate: String, selected: Boolean, onClick: () -> Unit) {
    val colors = FrameflowTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = FrameflowTheme.spacing.screen, vertical = FrameflowTheme.spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = name,
            modifier = Modifier.weight(1f),
            style = if (selected) FrameflowTheme.typography.bodyStrong else FrameflowTheme.typography.body,
            color = colors.textPrimary,
        )
        Text(text = bitrate, style = FrameflowTheme.typography.bodySmall, color = colors.textSecondary)
        Box(Modifier.padding(start = FrameflowTheme.spacing.md).size(20.dp)) {
            if (selected) FfIconImage(FfIcons.Check, contentDescription = null, tint = colors.accent)
        }
    }
}

/** The export at work: its title and percent (a moving bar for a photo), and Cancel. */
@Composable
internal fun ExportRunning(export: ExportState.Running, onCancel: () -> Unit, modifier: Modifier) {
    val spacing = FrameflowTheme.spacing
    val colors = FrameflowTheme.colors
    Column(
        modifier.padding(horizontal = spacing.xxl),
        verticalArrangement = Arrangement.spacedBy(spacing.md, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = export.job.title,
            style = FrameflowTheme.typography.bodyStrong,
            color = colors.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        if (export.job is ExportJob.Photo) {
            // A photo is drawn in one go: there is no share of it to tell.
            Text(stringResource(R.string.export_saving_photo), style = FrameflowTheme.typography.heading, color = colors.textPrimary)
            FfLinearProgress(progress = null, modifier = Modifier.fillMaxWidth())
        } else {
            Text(stringResource(R.string.export_percent, export.percent), style = FrameflowTheme.typography.title, color = colors.textPrimary)
            FfLinearProgress(progress = export.percent / PERCENT, modifier = Modifier.fillMaxWidth())
        }
        Text(
            text = stringResource(R.string.export_running_note),
            style = FrameflowTheme.typography.bodySmall,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
        )
        FfButton(text = stringResource(R.string.export_cancel), onClick = onCancel, style = FfButtonStyle.Secondary)
    }
}

/** Where the file was saved, with Share and Open. */
@Composable
internal fun ExportDone(export: ExportState.Done, snackbar: SnackbarHostState, modifier: Modifier) {
    val spacing = FrameflowTheme.spacing
    val colors = FrameflowTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val noApp = stringResource(R.string.export_no_app)
    val launch = { intent: Intent ->
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            scope.launch { snackbar.showSnackbar(noApp) }
        }
    }
    Column(
        modifier.padding(horizontal = spacing.xxl),
        verticalArrangement = Arrangement.spacedBy(spacing.md, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        FfIconImage(FfIcons.Check, contentDescription = null, modifier = Modifier.size(40.dp), tint = colors.accent)
        Text(
            text = stringResource(R.string.export_notification_saved, export.folder),
            modifier = Modifier.testTag(TestTags.EXPORT_SAVED),
            style = FrameflowTheme.typography.heading,
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
        )
        Text(
            text = export.job.title,
            style = FrameflowTheme.typography.bodySmall,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
            FfButton(text = stringResource(R.string.export_share), onClick = { launch(shareIntent(export)) }, icon = FfIcons.Share)
            FfButton(
                text = stringResource(R.string.export_open),
                onClick = { launch(openIntent(export)) },
                style = FfButtonStyle.Secondary,
                icon = FfIcons.OpenInNew,
            )
        }
    }
}

/** Why the export failed, with Try again. */
@Composable
internal fun ExportFailed(reason: ExportFailure.Reason, onRetry: () -> Unit, modifier: Modifier) {
    val spacing = FrameflowTheme.spacing
    val colors = FrameflowTheme.colors
    Column(
        modifier.padding(horizontal = spacing.xxl),
        verticalArrangement = Arrangement.spacedBy(spacing.md, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        FfIconImage(FfIcons.Error, contentDescription = null, modifier = Modifier.size(40.dp), tint = colors.danger)
        Text(stringResource(R.string.export_failed_title), style = FrameflowTheme.typography.heading, color = colors.textPrimary)
        Text(
            text = stringResource(reason.text),
            style = FrameflowTheme.typography.body,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
        )
        FfButton(text = stringResource(R.string.export_try_again), onClick = onRetry, icon = FfIcons.Refresh)
    }
}

/** Shares the saved file through the app the person picks, which may read it. */
private fun shareIntent(export: ExportState.Done): Intent {
    val send = Intent(Intent.ACTION_SEND)
        .setType(export.mimeType)
        .putExtra(Intent.EXTRA_STREAM, export.uri.toUri())
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return Intent.createChooser(send, null)
}

/** Opens the saved file in a player or viewer, which may read it. */
private fun openIntent(export: ExportState.Done): Intent =
    Intent(Intent.ACTION_VIEW)
        .setDataAndType(export.uri.toUri(), export.mimeType)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

internal val VideoCodec.label: String
    get() = when (this) {
        VideoCodec.H264 -> "H.264"
        VideoCodec.H265 -> "H.265"
    }

private val PhotoFormat.label: String
    get() = when (this) {
        PhotoFormat.JPEG -> "JPEG"
        PhotoFormat.PNG -> "PNG"
        PhotoFormat.WEBP -> "WebP"
    }

internal val ExportQuality.label: Int
    get() = when (this) {
        ExportQuality.SMALLER -> R.string.export_quality_smaller
        ExportQuality.RECOMMENDED -> R.string.export_quality_recommended
        ExportQuality.HIGHER -> R.string.export_quality_higher
    }

internal const val BITS_PER_MEGABIT = 1_000_000f
private const val PERCENT = 100f
private const val MIN_QUALITY = 50f
private const val MAX_QUALITY = 100f
