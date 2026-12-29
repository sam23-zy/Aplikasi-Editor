package com.frameflow.studio.feature.home

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.net.Uri
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.component.FfDivider
import com.frameflow.studio.core.designsystem.component.FfIconButton
import com.frameflow.studio.core.designsystem.component.FfLinearProgress
import com.frameflow.studio.core.designsystem.component.FfListRow
import com.frameflow.studio.core.designsystem.component.FfSectionHeader
import com.frameflow.studio.core.designsystem.component.FfSnackbarHost
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ProjectSummary
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.TimeFormat
import com.frameflow.studio.core.ui.ProjectThumbnail
import com.frameflow.studio.core.ui.TestTags
import kotlinx.coroutines.launch

/** What the system file picker offers for Import: any video or photo, from any app or drive. */
private val IMPORT_MIME_TYPES = arrayOf("video/*", "image/*")

/** Home, bound to its [HomeViewModel]. */
@Composable
internal fun HomeScreen(
    viewModel: HomeViewModel,
    onNewVideo: () -> Unit,
    onNewPhoto: () -> Unit,
    onOpenProject: (projectId: String, importSkipped: Int) -> Unit,
    onSeeAllProjects: () -> Unit,
    onOpenDrafts: () -> Unit,
    onOpenTemplates: () -> Unit,
    onOpenAiStudio: () -> Unit,
    onQuickTool: (HomeQuickTool) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val currentOnOpenProject by rememberUpdatedState(onOpenProject)

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { keepReadAccess(context, it) }
        viewModel.importFiles(uris.map(Uri::toString))
    }
    val onImport: () -> Unit = {
        try {
            filePicker.launch(IMPORT_MIME_TYPES)
        } catch (_: ActivityNotFoundException) {
            scope.launch { snackbar.showSnackbar(resources.getString(R.string.home_message_no_file_picker)) }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.effects.collect { effect ->
                when (effect) {
                    is HomeEffect.OpenEditor -> currentOnOpenProject(effect.projectId, effect.skipped)
                    is HomeEffect.ShowMessage -> {
                        snackbar.currentSnackbarData?.dismiss()
                        launch { snackbar.showSnackbar(effect.message.text(resources)) }
                    }
                }
            }
        }
    }

    HomeContent(
        state = state,
        snackbar = snackbar,
        onNewVideo = onNewVideo,
        onNewPhoto = onNewPhoto,
        onImport = onImport,
        onOpenProject = { currentOnOpenProject(it, 0) },
        onDismissResume = viewModel::dismissResume,
        onSeeAllProjects = onSeeAllProjects,
        onOpenDrafts = onOpenDrafts,
        onOpenTemplates = onOpenTemplates,
        onOpenAiStudio = onOpenAiStudio,
        onQuickTool = onQuickTool,
        onCancelImport = viewModel::cancelImport,
    )
}

/** Home as a function of its state. Tools that are not built yet answer here, with a message. */
@Composable
internal fun HomeContent(
    state: HomeUiState,
    snackbar: SnackbarHostState,
    onNewVideo: () -> Unit,
    onNewPhoto: () -> Unit,
    onImport: () -> Unit,
    onOpenProject: (projectId: String) -> Unit,
    onDismissResume: () -> Unit,
    onSeeAllProjects: () -> Unit,
    onOpenDrafts: () -> Unit,
    onOpenTemplates: () -> Unit,
    onOpenAiStudio: () -> Unit,
    onQuickTool: (HomeQuickTool) -> Unit,
    onCancelImport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FrameflowTheme.colors
    val spacing = FrameflowTheme.spacing
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val currentOnOpenAiStudio by rememberUpdatedState(onOpenAiStudio)

    val announceComing: (HomeTool) -> Unit = { tool ->
        val phase = checkNotNull(tool.arrivesInPhase)
        val message = resources.getString(R.string.home_tool_coming, resources.getString(tool.label), phase)
        val action = if (tool.isAi) resources.getString(R.string.home_open_ai_studio) else null
        // The newest tap wins, so the message always names the tool just tapped.
        snackbar.currentSnackbarData?.dismiss()
        scope.launch {
            val result = snackbar.showSnackbar(message, actionLabel = action, duration = SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) currentOnOpenAiStudio()
        }
    }
    val onTool: (HomeTool) -> Unit = { tool ->
        when (tool) {
            HomeTool.IMPORT -> onImport()
            HomeTool.TEMPLATES -> onOpenTemplates()
            HomeTool.TRIM -> onQuickTool(HomeQuickTool.TRIM)
            HomeTool.SPEED -> onQuickTool(HomeQuickTool.SPEED)
            HomeTool.COMPRESS -> onQuickTool(HomeQuickTool.COMPRESS)
            HomeTool.AUTO_EDIT -> onQuickTool(HomeQuickTool.AUTO_EDIT)
            HomeTool.AI_VIDEO, HomeTool.AI_PHOTO -> announceComing(tool)
        }
    }

    Box(modifier.fillMaxSize().background(colors.canvas)) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .verticalScroll(rememberScrollState())
                .padding(bottom = spacing.xxl),
        ) {
            Text(
                text = stringResource(R.string.home_wordmark),
                modifier = Modifier
                    .padding(horizontal = spacing.screen)
                    .padding(top = spacing.lg)
                    .semantics { heading() },
                style = FrameflowTheme.typography.wordmark,
                color = colors.textPrimary,
            )
            MainActions(onNewVideo, onNewPhoto, Modifier.padding(top = spacing.xl))
            state.resume?.let { project ->
                ResumeRow(
                    project = project,
                    onResume = { onOpenProject(project.id) },
                    onDismiss = onDismissResume,
                    modifier = Modifier.padding(top = spacing.lg),
                )
            }
            FfSectionHeader(title = stringResource(R.string.home_tools))
            HomeToolsRow(onTool)
            if (state.loaded) {
                RecentProjects(state, onOpenProject, onSeeAllProjects, onOpenDrafts)
            }
        }
        FfSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }

    state.importing?.let { ImportProgressDialog(it, onCancelImport) }
}

@Composable
private fun MainActions(onNewVideo: () -> Unit, onNewPhoto: () -> Unit, modifier: Modifier = Modifier) {
    val spacing = FrameflowTheme.spacing
    Row(
        modifier.fillMaxWidth().padding(horizontal = spacing.screen),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        FfButton(
            text = stringResource(R.string.home_new_video),
            onClick = onNewVideo,
            modifier = Modifier.weight(1f).height(56.dp).testTag(TestTags.HOME_NEW_VIDEO),
            icon = FfIcons.NewVideo,
        )
        FfButton(
            text = stringResource(R.string.home_new_photo),
            onClick = onNewPhoto,
            modifier = Modifier.weight(1f).height(56.dp).testTag(TestTags.HOME_NEW_PHOTO),
            style = FfButtonStyle.Secondary,
            icon = FfIcons.NewPhoto,
        )
    }
}

/** Offered after the app closed while a project was open in the editor. */
@Composable
private fun ResumeRow(project: ProjectSummary, onResume: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier) {
        FfDivider()
        FfListRow(
            title = stringResource(R.string.home_resume_title),
            subtitle = project.name,
            leading = { ProjectThumbnail(project.thumbnailPath, project.type, Modifier.size(48.dp)) },
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FfButton(
                        text = stringResource(R.string.home_resume),
                        onClick = onResume,
                        style = FfButtonStyle.Secondary,
                        compact = true,
                    )
                    FfIconButton(
                        icon = FfIcons.Close,
                        contentDescription = stringResource(R.string.home_resume_dismiss),
                        onClick = onDismiss,
                    )
                }
            },
        )
        FfDivider()
    }
}

@Composable
private fun RecentProjects(
    state: HomeUiState,
    onOpenProject: (projectId: String) -> Unit,
    onSeeAllProjects: () -> Unit,
    onOpenDrafts: () -> Unit,
) {
    val colors = FrameflowTheme.colors
    val spacing = FrameflowTheme.spacing
    val resources = LocalResources.current
    FfSectionHeader(
        title = stringResource(R.string.home_recent),
        actionLabel = if (state.recent.isEmpty()) null else stringResource(R.string.home_see_all),
        onAction = onSeeAllProjects,
    )
    if (state.recent.isEmpty()) {
        Text(
            text = stringResource(R.string.home_recent_empty),
            modifier = Modifier.padding(horizontal = spacing.screen, vertical = spacing.sm),
            style = FrameflowTheme.typography.bodySmall,
            color = colors.textTertiary,
        )
        return
    }
    val now = remember(state.recent) { System.currentTimeMillis() }
    state.recent.forEach { project ->
        FfListRow(
            title = project.name,
            subtitle = project.details(resources, now),
            leading = { ProjectThumbnail(project.thumbnailPath, project.type, Modifier.size(48.dp)) },
            onClick = { onOpenProject(project.id) },
        )
    }
    if (state.draftCount > 0) {
        FfDivider(Modifier.padding(top = spacing.sm), startInset = spacing.screen, endInset = spacing.screen)
        FfListRow(
            title = stringResource(R.string.home_drafts),
            icon = FfIcons.Draft,
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = state.draftCount.toString(),
                        style = FrameflowTheme.typography.numeric,
                        color = colors.textSecondary,
                    )
                    Spacer(Modifier.size(spacing.xs))
                    FfIconImage(FfIcons.ChevronRight, contentDescription = null, modifier = Modifier.size(18.dp), tint = colors.textTertiary)
                }
            },
            onClick = onOpenDrafts,
        )
    }
}

/** Real progress while picked files are read, then while the project is saved. */
@Composable
private fun ImportProgressDialog(progress: ImportProgress, onCancel: () -> Unit) {
    val colors = FrameflowTheme.colors
    val spacing = FrameflowTheme.spacing
    val reading = progress.done < progress.total
    // Back cancels, like the button; a tap outside does nothing, so an import is never lost by accident.
    Dialog(onDismissRequest = onCancel, properties = DialogProperties(dismissOnClickOutside = false)) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(colors.surface2, FrameflowTheme.shapes.large)
                .padding(start = spacing.xl, end = spacing.xl, top = spacing.xl, bottom = spacing.md),
        ) {
            Text(
                text = if (reading) {
                    stringResource(R.string.home_import_reading, progress.done, progress.total)
                } else {
                    stringResource(R.string.home_import_creating)
                },
                style = FrameflowTheme.typography.bodyStrong,
                color = colors.textPrimary,
            )
            Spacer(Modifier.height(spacing.md))
            FfLinearProgress(if (reading) progress.fraction else null)
            Spacer(Modifier.height(spacing.sm))
            FfButton(
                text = stringResource(R.string.home_import_cancel),
                onClick = onCancel,
                modifier = Modifier.align(Alignment.End),
                style = FfButtonStyle.Ghost,
                compact = true,
            )
        }
    }
}

/** "5 min. ago · 0:42" for a video, "Just now · Photo" for a photo. */
private fun ProjectSummary.details(resources: Resources, nowMillis: Long): String {
    val edited = if (nowMillis - updatedAtMillis < DateUtils.MINUTE_IN_MILLIS) {
        resources.getString(R.string.home_edited_just_now)
    } else {
        DateUtils.getRelativeTimeSpanString(
            updatedAtMillis,
            nowMillis,
            DateUtils.MINUTE_IN_MILLIS,
            DateUtils.FORMAT_ABBREV_RELATIVE,
        ).toString()
    }
    val length = when (type) {
        ProjectType.VIDEO -> TimeFormat.duration(durationUs)
        ProjectType.PHOTO -> resources.getString(R.string.home_project_photo)
    }
    return resources.getString(R.string.home_recent_details, edited, length)
}

private fun HomeMessage.text(resources: Resources): String = when (this) {
    HomeMessage.NothingImported -> resources.getString(R.string.home_message_nothing_imported)
    HomeMessage.ImportFailed -> resources.getString(R.string.home_message_import_failed)
}

/** Keeps read access to a picked file after the app restarts, where its provider allows it. */
private fun keepReadAccess(context: Context, uri: Uri) {
    try {
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    } catch (_: SecurityException) {
        // Not every provider grants lasting access; the file still works while the app runs.
    }
}
