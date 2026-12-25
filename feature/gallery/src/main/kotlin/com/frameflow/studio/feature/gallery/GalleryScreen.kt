package com.frameflow.studio.feature.gallery

import android.content.res.Resources
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.component.FfDivider
import com.frameflow.studio.core.designsystem.component.FfEmptyState
import com.frameflow.studio.core.designsystem.component.FfLinearProgress
import com.frameflow.studio.core.designsystem.component.FfSnackbarHost
import com.frameflow.studio.core.designsystem.component.FfSpinner
import com.frameflow.studio.core.designsystem.component.FfTabs
import com.frameflow.studio.core.designsystem.component.FfTopBar
import com.frameflow.studio.core.designsystem.icon.FfIcon
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.store.DeviceAlbum
import com.frameflow.studio.core.media.store.DeviceMedia
import kotlinx.coroutines.launch

@Composable
internal fun GalleryScreen(
    viewModel: GalleryViewModel,
    onClose: () -> Unit,
    onOpenEditor: (projectId: String, skipped: Int) -> Unit,
    onFinished: (skipped: Int) -> Unit,
    onPicked: (uris: List<String>, dates: List<Long>) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val kinds = state.mode.kinds
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // Whether this screen has asked yet, and whether Android has stopped showing the request.
    var asked by rememberSaveable { mutableStateOf(false) }
    var blocked by rememberSaveable { mutableStateOf(false) }
    fun currentAccess(): MediaAccessLevel = MediaPermissions.grantedLevel(context, kinds)
        ?: if (asked) MediaAccessLevel.DENIED else MediaAccessLevel.NOT_REQUESTED

    val permissionRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val access = currentAccess()
        blocked = access == MediaAccessLevel.DENIED && !MediaPermissions.canAskAgain(context)
        viewModel.onAccessChanged(access)
    }
    val askForAccess = {
        asked = true
        permissionRequest.launch(MediaPermissions.toRequest())
    }
    LaunchedEffect(Unit) {
        if (!asked && MediaPermissions.grantedLevel(context, kinds) == null) askForAccess()
    }
    LifecycleResumeEffect(viewModel) {
        // Access can change in Settings or the system dialog while we are away.
        viewModel.onAccessChanged(currentAccess())
        onPauseOrDispose { }
    }

    val onSystemPicked: (List<Uri>) -> Unit = { uris ->
        uris.forEach { MediaPermissions.keepAccess(context, it) }
        viewModel.onPickedWithSystemPicker(uris.map(Uri::toString))
    }
    val multiPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(MediaPermissions.systemPickerLimit(state.maxSelection)),
        onSystemPicked,
    )
    val singlePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        onSystemPicked(listOfNotNull(uri))
    }
    val useSystemPicker = {
        val request = PickVisualMediaRequest(MediaPermissions.pickerMediaType(kinds))
        if (state.maxSelection > 1) multiPicker.launch(request) else singlePicker.launch(request)
    }

    val currentOnOpenEditor by rememberUpdatedState(onOpenEditor)
    val currentOnFinished by rememberUpdatedState(onFinished)
    val currentOnPicked by rememberUpdatedState(onPicked)
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.effects.collect { effect ->
                when (effect) {
                    is GalleryEffect.OpenEditor -> currentOnOpenEditor(effect.projectId, effect.skipped)
                    is GalleryEffect.Finished -> currentOnFinished(effect.skipped)
                    is GalleryEffect.Picked -> currentOnPicked(effect.uris, effect.dates)
                    is GalleryEffect.ShowMessage -> {
                        snackbar.currentSnackbarData?.dismiss()
                        scope.launch { snackbar.showSnackbar(effect.message.text(resources)) }
                    }
                }
            }
        }
    }

    GalleryContent(
        state = state,
        blocked = blocked,
        snackbar = snackbar,
        onClose = onClose,
        onSelectTab = viewModel::selectTab,
        onOpenAlbum = viewModel::openAlbum,
        onCloseAlbum = viewModel::closeAlbum,
        onToggle = viewModel::toggle,
        onRemove = viewModel::remove,
        onPreview = viewModel::showPreview,
        onClosePreview = viewModel::closePreview,
        onConfirm = viewModel::confirm,
        onCancelImport = viewModel::cancelImport,
        onAllowAccess = askForAccess,
        onOpenSettings = { context.startActivity(MediaPermissions.settingsIntent(context)) },
        onUseSystemPicker = useSystemPicker,
        onManageAccess = askForAccess,
    )
}

@Composable
internal fun GalleryContent(
    state: GalleryUiState,
    blocked: Boolean,
    snackbar: SnackbarHostState,
    onClose: () -> Unit,
    onSelectTab: (GalleryTab) -> Unit,
    onOpenAlbum: (DeviceAlbum) -> Unit,
    onCloseAlbum: () -> Unit,
    onToggle: (DeviceMedia) -> Unit,
    onRemove: (Long) -> Unit,
    onPreview: (DeviceMedia) -> Unit,
    onClosePreview: () -> Unit,
    onConfirm: () -> Unit,
    onCancelImport: () -> Unit,
    onAllowAccess: () -> Unit,
    onOpenSettings: () -> Unit,
    onUseSystemPicker: () -> Unit,
    onManageAccess: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FrameflowTheme.colors
    val videoGrid = rememberLazyGridState()
    val photoGrid = rememberLazyGridState()
    val albumList = rememberLazyListState()
    val trayVisible = state.selectedItems.isNotEmpty()
    Box(modifier.fillMaxSize().background(colors.canvas)) {
        Column(Modifier.fillMaxSize()) {
            FfTopBar(title = stringResource(state.mode.titleRes()), onBack = onClose)
            when (state.access) {
                null -> Unit
                MediaAccessLevel.FULL, MediaAccessLevel.PARTIAL -> {
                    FfTabs(
                        titles = state.tabs.map { stringResource(it.titleRes()) },
                        selected = state.tabs.indexOf(state.tab),
                        onSelect = { onSelectTab(state.tabs[it]) },
                    )
                    if (state.access == MediaAccessLevel.PARTIAL) PartialAccessBanner(onManageAccess)
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        val bottom = if (trayVisible) PaddingValues() else WindowInsets.navigationBars.asPaddingValues()
                        when (state.tab) {
                            GalleryTab.VIDEO -> MediaTab(
                                items = state.videos,
                                state = state,
                                grid = videoGrid,
                                emptyIcon = FfIcons.Video,
                                emptyTitle = R.string.gallery_empty_videos,
                                contentPadding = bottom,
                                onToggle = onToggle,
                                onPreview = onPreview,
                            )
                            GalleryTab.PHOTO -> MediaTab(
                                items = state.photos,
                                state = state,
                                grid = photoGrid,
                                emptyIcon = FfIcons.Image,
                                emptyTitle = R.string.gallery_empty_photos,
                                contentPadding = bottom,
                                onToggle = onToggle,
                                onPreview = onPreview,
                            )
                            GalleryTab.ALBUM -> AlbumTab(
                                state = state,
                                albumList = albumList,
                                contentPadding = bottom,
                                onOpenAlbum = onOpenAlbum,
                                onCloseAlbum = onCloseAlbum,
                                onToggle = onToggle,
                                onPreview = onPreview,
                            )
                        }
                        FfSnackbarHost(
                            snackbar,
                            Modifier
                                .align(Alignment.BottomCenter)
                                .then(if (trayVisible) Modifier else Modifier.navigationBarsPadding()),
                        )
                    }
                    if (trayVisible) {
                        SelectionTray(
                            mode = state.mode,
                            maxSelection = state.maxSelection,
                            items = state.selectedItems,
                            totalDurationUs = state.totalDurationUs,
                            onRemove = onRemove,
                            onConfirm = onConfirm,
                        )
                    }
                }
                MediaAccessLevel.DENIED, MediaAccessLevel.NOT_REQUESTED -> Box(Modifier.weight(1f)) {
                    PermissionContent(
                        blocked = blocked,
                        onAllow = onAllowAccess,
                        onOpenSettings = onOpenSettings,
                        onUseSystemPicker = onUseSystemPicker,
                    )
                    FfSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
                }
            }
        }
        state.importProgress?.let { ImportOverlay(it, state.mode, onCancelImport) }
    }
    state.previewItem?.let { item ->
        MediaPreview(
            item = item,
            order = state.selection.orderOf(item.id),
            onToggle = { onToggle(item) },
            onDismiss = onClosePreview,
        )
    }
    BackHandler(enabled = state.isImporting, onBack = onCancelImport)
    BackHandler(enabled = !state.isImporting && state.tab == GalleryTab.ALBUM && state.openAlbum != null, onBack = onCloseAlbum)
}

@Composable
private fun MediaTab(
    items: List<DeviceMedia>,
    state: GalleryUiState,
    grid: LazyGridState,
    emptyIcon: FfIcon,
    @StringRes emptyTitle: Int,
    contentPadding: PaddingValues,
    onToggle: (DeviceMedia) -> Unit,
    onPreview: (DeviceMedia) -> Unit,
) {
    when {
        items.isNotEmpty() -> MediaGrid(
            items = items,
            selection = state.selection,
            onToggle = onToggle,
            onPreview = onPreview,
            state = grid,
            contentPadding = contentPadding,
        )
        state.loading -> Loading()
        else -> LibraryEmpty(emptyIcon, emptyTitle, partial = state.access == MediaAccessLevel.PARTIAL)
    }
}

@Composable
private fun AlbumTab(
    state: GalleryUiState,
    albumList: LazyListState,
    contentPadding: PaddingValues,
    onOpenAlbum: (DeviceAlbum) -> Unit,
    onCloseAlbum: () -> Unit,
    onToggle: (DeviceMedia) -> Unit,
    onPreview: (DeviceMedia) -> Unit,
) {
    val album = state.openAlbum
    when {
        album != null -> Column(Modifier.fillMaxSize()) {
            AlbumHeader(album, onCloseAlbum)
            key(album.id) {
                MediaGrid(
                    items = state.albumItems,
                    selection = state.selection,
                    onToggle = onToggle,
                    onPreview = onPreview,
                    contentPadding = contentPadding,
                )
            }
        }
        state.albums.isNotEmpty() -> AlbumList(state.albums, onOpenAlbum, state = albumList, contentPadding = contentPadding)
        state.loading -> Loading()
        else -> LibraryEmpty(FfIcons.Album, R.string.gallery_empty_albums, partial = state.access == MediaAccessLevel.PARTIAL)
    }
}

@Composable
private fun Loading() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { FfSpinner() }
}

@Composable
private fun LibraryEmpty(icon: FfIcon, @StringRes title: Int, partial: Boolean) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        FfEmptyState(
            icon = icon,
            title = stringResource(title),
            message = stringResource(if (partial) R.string.gallery_empty_message_partial else R.string.gallery_empty_message),
        )
    }
}

/** Android 14+ partial access: say so, and offer to share more. */
@Composable
private fun PartialAccessBanner(onManage: () -> Unit) {
    val colors = FrameflowTheme.colors
    Column(Modifier.fillMaxWidth().background(colors.surface1)) {
        Row(
            Modifier.fillMaxWidth().padding(start = FrameflowTheme.spacing.screen, end = FrameflowTheme.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FfIconImage(FfIcons.Info, null, Modifier.size(18.dp), tint = colors.textSecondary)
            Spacer(Modifier.width(FrameflowTheme.spacing.md))
            Text(
                text = stringResource(R.string.gallery_partial_banner),
                modifier = Modifier.weight(1f).padding(vertical = 10.dp),
                style = FrameflowTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
            FfButton(
                text = stringResource(R.string.gallery_partial_manage),
                onClick = onManage,
                style = FfButtonStyle.Ghost,
                compact = true,
            )
        }
        FfDivider()
    }
}

/** Real progress while items are read, then the save; blocks the grid until done or cancelled. */
@Composable
private fun ImportOverlay(progress: ImportProgress, mode: GalleryMode, onCancel: () -> Unit) {
    val colors = FrameflowTheme.colors
    val spacing = FrameflowTheme.spacing
    // One file to check, not a count of files read.
    val reading = !mode.isRelink && mode != GalleryMode.REPLACE_CLIP && mode != GalleryMode.CUTOUT_BACKGROUND && progress.done < progress.total
    Box(
        Modifier
            .fillMaxSize()
            .background(colors.scrim)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {}),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .padding(horizontal = spacing.xxl)
                .fillMaxWidth()
                .background(colors.surface2, FrameflowTheme.shapes.large)
                .padding(start = spacing.xl, end = spacing.xl, top = spacing.xl, bottom = spacing.md),
        ) {
            Text(
                text = when {
                    reading -> stringResource(R.string.gallery_progress_reading, progress.done, progress.total)
                    else -> stringResource(mode.finishingRes())
                },
                style = FrameflowTheme.typography.bodyStrong,
                color = colors.textPrimary,
            )
            Spacer(Modifier.height(spacing.md))
            FfLinearProgress(if (reading) progress.fraction else null)
            Spacer(Modifier.height(spacing.sm))
            FfButton(
                text = stringResource(R.string.gallery_cancel),
                onClick = onCancel,
                modifier = Modifier.align(Alignment.End),
                style = FfButtonStyle.Ghost,
                compact = true,
            )
        }
    }
}

@StringRes
private fun GalleryMode.titleRes(): Int = when (this) {
    GalleryMode.NEW_VIDEO_PROJECT -> R.string.gallery_title_new_video
    GalleryMode.NEW_PHOTO_PROJECT -> R.string.gallery_title_new_photo
    GalleryMode.ADD_TO_PROJECT -> R.string.gallery_title_add
    GalleryMode.RELINK_VIDEO -> R.string.gallery_title_relink_video
    GalleryMode.RELINK_IMAGE -> R.string.gallery_title_relink_photo
    GalleryMode.QUICK_TRIM -> R.string.gallery_title_quick_trim
    GalleryMode.QUICK_SPEED -> R.string.gallery_title_quick_speed
    GalleryMode.QUICK_SCENES -> R.string.gallery_title_quick_scenes
    GalleryMode.ADD_LAYERS -> R.string.gallery_title_add_layers
    GalleryMode.COMPRESS -> R.string.gallery_title_compress
    GalleryMode.ADD_OVERLAY -> R.string.gallery_title_add_overlay
    GalleryMode.AUTO_EDIT -> R.string.gallery_title_auto_edit
    GalleryMode.TEMPLATE -> R.string.gallery_title_template
    GalleryMode.TEMPLATE_SLOT, GalleryMode.REPLACE_CLIP -> R.string.gallery_title_replace_clip
    GalleryMode.QUICK_CUTOUT -> R.string.gallery_title_quick_cutout
    GalleryMode.CUTOUT_BACKGROUND -> R.string.gallery_title_cutout_background
    GalleryMode.QUICK_RETOUCH -> R.string.gallery_title_quick_retouch
    GalleryMode.QUICK_ERASE -> R.string.gallery_title_quick_erase
    GalleryMode.QUICK_UPSCALE -> R.string.gallery_title_quick_upscale
    GalleryMode.QUICK_ENHANCE -> R.string.gallery_title_quick_enhance
    GalleryMode.QUICK_REFRAME -> R.string.gallery_title_quick_reframe
    GalleryMode.QUICK_CAPTIONS -> R.string.gallery_title_quick_captions
}

@StringRes
internal fun GalleryMode.actionRes(): Int = when (this) {
    GalleryMode.NEW_VIDEO_PROJECT, GalleryMode.NEW_PHOTO_PROJECT -> R.string.gallery_action_create
    GalleryMode.QUICK_TRIM, GalleryMode.QUICK_SPEED, GalleryMode.QUICK_SCENES, GalleryMode.QUICK_CUTOUT, GalleryMode.QUICK_RETOUCH,
    GalleryMode.QUICK_ERASE, GalleryMode.QUICK_UPSCALE, GalleryMode.QUICK_ENHANCE, GalleryMode.QUICK_REFRAME, GalleryMode.QUICK_CAPTIONS,
    GalleryMode.COMPRESS,
    -> R.string.gallery_action_open
    GalleryMode.ADD_TO_PROJECT, GalleryMode.ADD_LAYERS, GalleryMode.ADD_OVERLAY -> R.string.gallery_action_add
    GalleryMode.RELINK_VIDEO, GalleryMode.RELINK_IMAGE, GalleryMode.TEMPLATE_SLOT, GalleryMode.REPLACE_CLIP -> R.string.gallery_action_replace
    GalleryMode.AUTO_EDIT, GalleryMode.TEMPLATE -> R.string.gallery_action_next
    GalleryMode.CUTOUT_BACKGROUND -> R.string.gallery_action_use
}

@StringRes
private fun GalleryMode.finishingRes(): Int = when (this) {
    GalleryMode.NEW_VIDEO_PROJECT, GalleryMode.NEW_PHOTO_PROJECT, GalleryMode.QUICK_TRIM, GalleryMode.QUICK_SPEED, GalleryMode.QUICK_SCENES,
    GalleryMode.QUICK_CUTOUT, GalleryMode.QUICK_RETOUCH, GalleryMode.QUICK_ERASE, GalleryMode.QUICK_UPSCALE, GalleryMode.QUICK_ENHANCE,
    GalleryMode.QUICK_REFRAME, GalleryMode.QUICK_CAPTIONS,
    -> R.string.gallery_progress_creating
    GalleryMode.ADD_TO_PROJECT, GalleryMode.ADD_LAYERS, GalleryMode.ADD_OVERLAY -> R.string.gallery_progress_adding
    // Compress, Auto Edit and templates take the picks as they are, at once, so this is never on screen for them.
    GalleryMode.RELINK_VIDEO, GalleryMode.RELINK_IMAGE, GalleryMode.REPLACE_CLIP, GalleryMode.COMPRESS, GalleryMode.AUTO_EDIT,
    GalleryMode.TEMPLATE, GalleryMode.TEMPLATE_SLOT, GalleryMode.CUTOUT_BACKGROUND,
    -> R.string.gallery_progress_checking
}

@StringRes
private fun GalleryTab.titleRes(): Int = when (this) {
    GalleryTab.VIDEO -> R.string.gallery_tab_video
    GalleryTab.PHOTO -> R.string.gallery_tab_photo
    GalleryTab.ALBUM -> R.string.gallery_tab_album
}

private fun GalleryMessage.text(resources: Resources): String = when (this) {
    is GalleryMessage.LimitReached -> resources.getQuantityString(R.plurals.gallery_message_limit, max, max)
    GalleryMessage.NothingImported -> resources.getString(R.string.gallery_message_nothing_imported)
    GalleryMessage.CannotUse -> resources.getString(R.string.gallery_message_cannot_use)
    GalleryMessage.ProjectUnavailable -> resources.getString(R.string.gallery_message_project_unavailable)
    GalleryMessage.ImportFailed -> resources.getString(R.string.gallery_message_import_failed)
    GalleryMessage.NoRoomForOverlay -> resources.getString(R.string.gallery_message_no_room_overlay)
    GalleryMessage.TooShortToReplace -> resources.getString(R.string.gallery_message_too_short)
}
