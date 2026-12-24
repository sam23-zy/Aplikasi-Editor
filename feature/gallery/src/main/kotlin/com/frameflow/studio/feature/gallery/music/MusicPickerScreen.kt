package com.frameflow.studio.feature.gallery.music

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.component.FfDivider
import com.frameflow.studio.core.designsystem.component.FfEmptyState
import com.frameflow.studio.core.designsystem.component.FfIconButton
import com.frameflow.studio.core.designsystem.component.FfListRow
import com.frameflow.studio.core.designsystem.component.FfSearchField
import com.frameflow.studio.core.designsystem.component.FfSpinner
import com.frameflow.studio.core.designsystem.component.FfTabs
import com.frameflow.studio.core.designsystem.component.FfTopBar
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.store.DeviceAudio
import com.frameflow.studio.core.model.TimeFormat
import com.frameflow.studio.feature.gallery.MediaAccessLevel
import com.frameflow.studio.feature.gallery.MediaPermissions
import com.frameflow.studio.feature.gallery.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Lists the device's sounds and, with [showLibrary], the built-in music; [onPicked] gets the chosen
 * sound's URI and a name to show for it.
 */
@Composable
internal fun MusicPickerScreen(
    viewModel: MusicPickerViewModel,
    showLibrary: Boolean,
    onClose: () -> Unit,
    onPicked: (uri: String, name: String) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Whether this screen has asked yet, and whether Android has stopped showing the request.
    var asked by rememberSaveable { mutableStateOf(false) }
    var blocked by rememberSaveable { mutableStateOf(false) }
    fun currentAccess(): MediaAccessLevel = when {
        AudioPermissions.granted(context) -> MediaAccessLevel.FULL
        asked -> MediaAccessLevel.DENIED
        else -> MediaAccessLevel.NOT_REQUESTED
    }

    val permissionRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        val access = currentAccess()
        blocked = access == MediaAccessLevel.DENIED && !AudioPermissions.canAskAgain(context)
        viewModel.onAccessChanged(access)
    }
    val askForAccess = {
        asked = true
        permissionRequest.launch(AudioPermissions.toRequest())
    }
    LaunchedEffect(Unit) {
        if (!asked && !AudioPermissions.granted(context)) askForAccess()
    }
    LifecycleResumeEffect(viewModel) {
        // Access can change in Settings or the system dialog while we are away.
        viewModel.onAccessChanged(currentAccess())
        onPauseOrDispose { }
    }
    LifecycleStartEffect(viewModel) {
        onStopOrDispose { viewModel.onLeave() }
    }

    val currentOnPicked by rememberUpdatedState(onPicked)
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is MusicPickerEffect.Picked -> currentOnPicked(effect.uri, effect.name)
            }
        }
    }
    val unnamed = stringResource(R.string.music_unnamed_song)
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            MediaPermissions.keepAccess(context, uri)
            scope.launch { currentOnPicked(uri.toString(), songNameOf(context.contentResolver, uri) ?: unnamed) }
        }
    }

    MusicPickerContent(
        state = state,
        blocked = blocked,
        showLibrary = showLibrary,
        onClose = onClose,
        onSelectTab = viewModel::selectTab,
        onQueryChange = viewModel::onQueryChange,
        onTogglePreview = viewModel::togglePreview,
        onPick = { track ->
            viewModel.onLeave()
            onPicked(track.uri, track.title)
        },
        onToggleLibraryPreview = viewModel::toggleLibraryPreview,
        onPickLibrary = viewModel::pickLibrary,
        onAllowAccess = askForAccess,
        onOpenSettings = { context.startActivity(MediaPermissions.settingsIntent(context)) },
        onBrowseFiles = {
            viewModel.onLeave()
            files.launch(arrayOf("audio/*"))
        },
    )
}

@Composable
internal fun MusicPickerContent(
    state: MusicPickerUiState,
    blocked: Boolean,
    showLibrary: Boolean,
    onClose: () -> Unit,
    onSelectTab: (MusicTab) -> Unit,
    onQueryChange: (String) -> Unit,
    onTogglePreview: (DeviceAudio) -> Unit,
    onPick: (DeviceAudio) -> Unit,
    onToggleLibraryPreview: (MusicTrack) -> Unit,
    onPickLibrary: (MusicTrack) -> Unit,
    onAllowAccess: () -> Unit,
    onOpenSettings: () -> Unit,
    onBrowseFiles: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FrameflowTheme.colors
    val spacing = FrameflowTheme.spacing
    val canRead = state.access?.canRead == true
    val tab = if (showLibrary) state.tab else MusicTab.PHONE
    val search = rememberTextFieldState(state.query)
    val currentOnQueryChange by rememberUpdatedState(onQueryChange)
    LaunchedEffect(search) {
        // Only what the user types: the field already starts from the saved query.
        snapshotFlow { search.text.toString() }.drop(1).collect { currentOnQueryChange(it) }
    }
    Column(modifier.fillMaxSize().background(colors.canvas)) {
        if (tab == MusicTab.PHONE && canRead && state.tracks.isNotEmpty()) {
            FfTopBar(title = null, onBack = onClose, titleContent = {
                FfSearchField(search, stringResource(R.string.music_search), Modifier.padding(end = spacing.sm))
            })
        } else {
            FfTopBar(title = stringResource(R.string.music_title), onBack = onClose)
        }
        if (showLibrary) {
            FfTabs(
                titles = MusicTab.entries.map { stringResource(it.titleRes) },
                selected = tab.ordinal,
                onSelect = { onSelectTab(MusicTab.entries[it]) },
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                tab == MusicTab.LIBRARY -> LibraryList(state, onToggleLibraryPreview, onPickLibrary)
                state.access == null -> Unit
                !canRead -> AudioPermissionContent(blocked, onAllowAccess, onOpenSettings, onBrowseFiles)
                !state.loaded -> FfSpinner(Modifier.align(Alignment.Center), size = 28.dp)
                state.tracks.isEmpty() -> FfEmptyState(
                    icon = FfIcons.Music,
                    title = stringResource(R.string.music_empty_title),
                    message = stringResource(R.string.music_empty_message),
                    actionLabel = stringResource(R.string.music_browse_files),
                    onAction = onBrowseFiles,
                    modifier = Modifier.align(Alignment.Center).navigationBarsPadding(),
                )
                else -> TrackList(state, onTogglePreview, onPick, onBrowseFiles)
            }
        }
    }
}

@Composable
private fun TrackList(
    state: MusicPickerUiState,
    onTogglePreview: (DeviceAudio) -> Unit,
    onPick: (DeviceAudio) -> Unit,
    onBrowseFiles: () -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = WindowInsets.navigationBars.asPaddingValues()) {
        item(key = "browse") {
            FfListRow(
                title = stringResource(R.string.music_browse_files),
                subtitle = stringResource(R.string.music_browse_files_hint),
                icon = FfIcons.FileOpen,
                onClick = onBrowseFiles,
            )
            FfDivider()
        }
        if (state.shown.isEmpty()) {
            item(key = "none") {
                FfEmptyState(
                    icon = FfIcons.Search,
                    title = stringResource(R.string.music_no_matches),
                    message = stringResource(R.string.music_no_matches_message),
                )
            }
        }
        itemsIndexed(state.shown, key = { _, track -> track.uri }) { index, track ->
            TrackRow(track, index, playing = track.uri == state.playingUri, onTogglePreview, onPick)
        }
    }
}

@Composable
private fun TrackRow(
    track: DeviceAudio,
    index: Int,
    playing: Boolean,
    onTogglePreview: (DeviceAudio) -> Unit,
    onPick: (DeviceAudio) -> Unit,
) {
    val length = TimeFormat.duration(track.durationMs * 1_000)
    FfListRow(
        title = track.title,
        subtitle = track.artist?.let { stringResource(R.string.music_track_detail, it, length) } ?: length,
        leading = {
            FfIconButton(
                icon = if (playing) FfIcons.Pause else FfIcons.Play,
                contentDescription = stringResource(
                    if (playing) R.string.music_cd_stop_preview else R.string.music_cd_play_preview,
                    track.title,
                ),
                onClick = { onTogglePreview(track) },
                modifier = Modifier.testTag("music_play_$index"),
                tint = if (playing) FrameflowTheme.colors.accent else FrameflowTheme.colors.textSecondary,
            )
        },
        onClick = { onPick(track) },
    )
}

private val MusicTab.titleRes: Int
    get() = when (this) {
        MusicTab.PHONE -> R.string.music_tab_phone
        MusicTab.LIBRARY -> R.string.music_tab_library
    }

/** The built-in tracks: a row previews or picks one, saying so while its file is made the first time. */
@Composable
private fun LibraryList(
    state: MusicPickerUiState,
    onTogglePreview: (MusicTrack) -> Unit,
    onPick: (MusicTrack) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = WindowInsets.navigationBars.asPaddingValues()) {
        item(key = "about") {
            Text(
                text = stringResource(R.string.music_library_hint),
                modifier = Modifier.padding(horizontal = FrameflowTheme.spacing.screen, vertical = FrameflowTheme.spacing.md),
                style = FrameflowTheme.typography.caption,
                color = FrameflowTheme.colors.textSecondary,
            )
        }
        itemsIndexed(state.library, key = { _, track -> track.id }) { index, track ->
            LibraryRow(
                track = track,
                index = index,
                playing = track == state.playingTrack,
                preparing = track == state.preparing,
                failed = track == state.failedTrack,
                onTogglePreview = onTogglePreview,
                onPick = onPick,
            )
        }
    }
}

@Composable
private fun LibraryRow(
    track: MusicTrack,
    index: Int,
    playing: Boolean,
    preparing: Boolean,
    failed: Boolean,
    onTogglePreview: (MusicTrack) -> Unit,
    onPick: (MusicTrack) -> Unit,
) {
    val colors = FrameflowTheme.colors
    FfListRow(
        title = track.title,
        subtitle = when {
            preparing -> stringResource(R.string.music_preparing)
            failed -> stringResource(R.string.music_prepare_failed)
            else -> stringResource(R.string.music_library_detail, track.bpm, TimeFormat.duration(track.durationUs))
        },
        leading = {
            val stopping = playing || preparing
            val label = stringResource(
                if (stopping) R.string.music_cd_stop_preview else R.string.music_cd_play_preview,
                track.title,
            )
            IconButton(
                onClick = { onTogglePreview(track) },
                modifier = Modifier.testTag("library_play_$index").semantics { contentDescription = label },
                colors = IconButtonDefaults.iconButtonColors(contentColor = if (stopping) colors.accent else colors.textSecondary),
            ) {
                // While its file is made the first time the button says so, and still stops the preview.
                if (preparing) {
                    FfSpinner(size = 20.dp)
                } else {
                    FfIconImage(if (playing) FfIcons.Pause else FfIcons.Play, null, Modifier.size(24.dp), tint = LocalContentColor.current)
                }
            }
        },
        onClick = { onPick(track) },
    )
}

/** The name [uri]'s provider gives it, without its extension, or null when it gives none. */
private suspend fun songNameOf(resolver: ContentResolver, uri: Uri): String? = withContext(Dispatchers.IO) {
    try {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            val name = if (cursor.moveToFirst()) cursor.getString(0)?.trim() else null
            name?.substringBeforeLast('.')?.trim()?.ifBlank { name }?.takeIf { it.isNotBlank() }
        }
    } catch (_: Exception) {
        null
    }
}

/** Why the picker asks, the way to allow it (or Settings once Android stops asking), and the file picker. */
@Composable
private fun AudioPermissionContent(
    blocked: Boolean,
    onAllow: () -> Unit,
    onOpenSettings: () -> Unit,
    onBrowseFiles: () -> Unit,
) {
    val colors = FrameflowTheme.colors
    val spacing = FrameflowTheme.spacing
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = spacing.xxl, vertical = spacing.xxxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        FfIconImage(FfIcons.Music, null, Modifier.size(40.dp), tint = colors.textTertiary)
        Spacer(Modifier.height(spacing.lg))
        Text(
            text = stringResource(R.string.music_permission_title),
            modifier = Modifier.semantics { heading() },
            style = FrameflowTheme.typography.heading,
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(spacing.sm))
        Text(
            text = stringResource(if (blocked) R.string.music_permission_blocked else R.string.music_permission_message),
            style = FrameflowTheme.typography.body,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(spacing.xl))
        if (blocked) {
            FfButton(stringResource(R.string.gallery_permission_settings), onOpenSettings)
        } else {
            FfButton(stringResource(R.string.gallery_permission_allow), onAllow)
        }
        Spacer(Modifier.height(spacing.sm))
        FfButton(
            text = stringResource(R.string.music_browse_files),
            onClick = onBrowseFiles,
            style = FfButtonStyle.Ghost,
        )
    }
}
