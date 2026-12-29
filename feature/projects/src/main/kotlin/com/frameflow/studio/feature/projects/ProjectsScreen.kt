package com.frameflow.studio.feature.projects

import android.content.ActivityNotFoundException
import android.content.res.Resources
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.frameflow.studio.core.data.project.ProjectFileCodec
import com.frameflow.studio.core.designsystem.component.FfChip
import com.frameflow.studio.core.designsystem.component.FfEmptyState
import com.frameflow.studio.core.designsystem.component.FfIconButton
import com.frameflow.studio.core.designsystem.component.FfLinearProgress
import com.frameflow.studio.core.designsystem.component.FfSearchField
import com.frameflow.studio.core.designsystem.component.FfSnackbarHost
import com.frameflow.studio.core.designsystem.component.FfTextFieldDialog
import com.frameflow.studio.core.designsystem.component.FfTopBar
import com.frameflow.studio.core.designsystem.icon.FfIcon
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ProjectFilter
import com.frameflow.studio.core.model.ProjectSort
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/**
 * Any file: a project file has no registered type, so storage apps label it inconsistently.
 * Its contents are checked on import.
 */
private val PROJECT_FILE_TYPES = arrayOf("*/*")

/** Projects, bound to its [ProjectsViewModel]. */
@Composable
internal fun ProjectsScreen(
    viewModel: ProjectsViewModel,
    onOpenProject: (projectId: String) -> Unit,
    onNewVideo: () -> Unit,
    onOpenTrash: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val currentOnOpenProject by rememberUpdatedState(onOpenProject)

    val exportTarget = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(ProjectFileCodec.MIME_TYPE),
    ) { uri -> viewModel.onExportTarget(uri?.toString()) }
    val importSource = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        viewModel.onImportSource(uri?.toString())
    }
    val showMessage: (String) -> Unit = { text ->
        snackbar.currentSnackbarData?.dismiss()
        scope.launch { snackbar.showSnackbar(text) }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.effects.collect { effect ->
                when (effect) {
                    is ProjectsEffect.RequestExport -> try {
                        exportTarget.launch(effect.suggestedName)
                    } catch (_: ActivityNotFoundException) {
                        viewModel.onExportTarget(null)
                        showMessage(resources.getString(R.string.projects_message_no_file_app))
                    }
                    ProjectsEffect.RequestImport -> try {
                        importSource.launch(PROJECT_FILE_TYPES)
                    } catch (_: ActivityNotFoundException) {
                        showMessage(resources.getString(R.string.projects_message_no_file_app))
                    }
                    is ProjectsEffect.OpenEditor -> currentOnOpenProject(effect.projectId)
                    is ProjectsEffect.MovedToTrash -> {
                        snackbar.currentSnackbarData?.dismiss()
                        scope.launch {
                            val result = snackbar.showSnackbar(
                                message = resources.getString(R.string.projects_moved_to_trash, effect.name),
                                actionLabel = resources.getString(R.string.projects_undo),
                                duration = SnackbarDuration.Long,
                            )
                            if (result == SnackbarResult.ActionPerformed) viewModel.undoDelete(effect.projectId)
                        }
                    }
                    is ProjectsEffect.ShowMessage -> showMessage(effect.message.text(resources))
                }
            }
        }
    }

    ProjectsContent(
        state = state,
        snackbar = snackbar,
        onQueryChange = viewModel::setQuery,
        onFilterChange = viewModel::setFilter,
        onSortChange = viewModel::setSort,
        onClearSearchAndFilter = viewModel::clearSearchAndFilter,
        onOpenProject = { currentOnOpenProject(it) },
        onRename = viewModel::rename,
        onDuplicate = viewModel::duplicate,
        onExport = viewModel::requestExport,
        onDelete = viewModel::delete,
        onImport = viewModel::requestImport,
        onOpenTrash = onOpenTrash,
        onNewVideo = onNewVideo,
    )
}

/** Projects as a function of its state. */
@Composable
internal fun ProjectsContent(
    state: ProjectsUiState,
    snackbar: SnackbarHostState,
    onQueryChange: (String) -> Unit,
    onFilterChange: (ProjectFilter) -> Unit,
    onSortChange: (ProjectSort) -> Unit,
    onClearSearchAndFilter: () -> Unit,
    onOpenProject: (projectId: String) -> Unit,
    onRename: (projectId: String, name: String) -> Unit,
    onDuplicate: (projectId: String) -> Unit,
    onExport: (projectId: String) -> Unit,
    onDelete: (projectId: String) -> Unit,
    onImport: () -> Unit,
    onOpenTrash: () -> Unit,
    onNewVideo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FrameflowTheme.colors
    val spacing = FrameflowTheme.spacing
    val search = rememberTextFieldState(state.query)
    val currentOnQueryChange by rememberUpdatedState(onQueryChange)
    LaunchedEffect(search) {
        // Only what the user types: the field already starts from the saved query.
        snapshotFlow { search.text.toString() }.drop(1).collect { currentOnQueryChange(it) }
    }
    var menuFor by rememberSaveable { mutableStateOf<String?>(null) }
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }

    Box(modifier.fillMaxSize().background(colors.canvas)) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        ) {
            FfTopBar(title = stringResource(R.string.projects_title), large = true) {
                OverflowMenu(state.trashCount, onImport, onOpenTrash)
            }
            // A fixed slot, so the list does not jump when a copy, export or import starts.
            Box(Modifier.fillMaxWidth().height(3.dp).padding(horizontal = spacing.screen)) {
                if (state.working) FfLinearProgress(progress = null)
            }
            when {
                !state.loaded -> Unit
                state.hasNoProjects -> CenteredEmptyState {
                    FfEmptyState(
                        icon = FfIcons.Movie,
                        title = stringResource(R.string.projects_empty_title),
                        message = stringResource(R.string.projects_empty_message),
                        actionLabel = stringResource(R.string.projects_new_video),
                        onAction = onNewVideo,
                    )
                }
                else -> {
                    FfSearchField(
                        state = search,
                        placeholder = stringResource(R.string.projects_search),
                        modifier = Modifier.padding(horizontal = spacing.screen).padding(top = spacing.sm),
                    )
                    FilterChips(state.filter, onFilterChange, Modifier.padding(top = spacing.md))
                    Row(
                        Modifier.fillMaxWidth().padding(start = spacing.screen, end = spacing.xs, top = spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (state.showsCount) {
                            Text(
                                text = pluralStringResource(R.plurals.projects_count, state.projects.size, state.projects.size),
                                modifier = Modifier.weight(1f),
                                style = FrameflowTheme.typography.caption,
                                color = colors.textTertiary,
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                        SortControl(state.sort, onSortChange)
                    }
                    if (state.hasNoMatches) {
                        CenteredEmptyState {
                            FfEmptyState(
                                icon = FfIcons.Search,
                                title = stringResource(R.string.projects_no_matches_title),
                                message = stringResource(R.string.projects_no_matches_message),
                                actionLabel = stringResource(R.string.projects_clear_search),
                                onAction = {
                                    search.clearText()
                                    onClearSearchAndFilter()
                                },
                            )
                        }
                    } else {
                        ProjectGrid(state.projects, onOpen = onOpenProject, onMenu = { menuFor = it })
                    }
                }
            }
        }
        FfSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }

    menuFor?.let { id -> state.projects.firstOrNull { it.id == id } }?.let { project ->
        val act: (action: (String) -> Unit) -> () -> Unit = { action ->
            {
                menuFor = null
                action(project.id)
            }
        }
        ProjectMenu(
            project = project,
            onDismiss = { menuFor = null },
            onOpen = act(onOpenProject),
            onRename = act { renaming = it },
            onDuplicate = act(onDuplicate),
            onExport = act(onExport),
            onDelete = act(onDelete),
        )
    }
    renaming?.let { id -> state.projects.firstOrNull { it.id == id } }?.let { project ->
        FfTextFieldDialog(
            title = stringResource(R.string.projects_rename_title),
            initialValue = project.name,
            confirmLabel = stringResource(R.string.projects_rename),
            dismissLabel = stringResource(R.string.projects_cancel),
            onConfirm = { name ->
                renaming = null
                onRename(project.id, name)
            },
            onDismiss = { renaming = null },
        )
    }
}

@Composable
private fun ColumnScope.CenteredEmptyState(content: @Composable () -> Unit) {
    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun FilterChips(selected: ProjectFilter, onSelect: (ProjectFilter) -> Unit, modifier: Modifier = Modifier) {
    val spacing = FrameflowTheme.spacing
    Row(
        modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = spacing.screen)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        ProjectFilter.entries.forEach { filter ->
            FfChip(text = stringResource(filter.label), selected = filter == selected, onClick = { onSelect(filter) })
        }
    }
}

/** The current order, which opens the list of orders. */
@Composable
private fun SortControl(sort: ProjectSort, onSortChange: (ProjectSort) -> Unit) {
    val colors = FrameflowTheme.colors
    val spacing = FrameflowTheme.spacing
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier
                .clip(FrameflowTheme.shapes.small)
                .clickable(onClickLabel = stringResource(R.string.projects_sort_change), role = Role.Button) { open = true }
                .heightIn(min = 48.dp)
                .padding(horizontal = spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FfIconImage(FfIcons.Sort, contentDescription = null, modifier = Modifier.size(16.dp), tint = colors.textSecondary)
            Spacer(Modifier.width(spacing.xs))
            Text(stringResource(sort.label), style = FrameflowTheme.typography.bodySmall, color = colors.textSecondary)
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            containerColor = colors.surface2,
            shape = FrameflowTheme.shapes.medium,
        ) {
            ProjectSort.entries.forEach { option ->
                val chosen = option == sort
                DropdownMenuItem(
                    text = { Text(stringResource(option.label), style = FrameflowTheme.typography.body, color = colors.textPrimary) },
                    trailingIcon = {
                        if (chosen) {
                            FfIconImage(FfIcons.Check, contentDescription = null, modifier = Modifier.size(18.dp), tint = colors.textPrimary)
                        } else {
                            Spacer(Modifier.size(18.dp))
                        }
                    },
                    onClick = {
                        open = false
                        onSortChange(option)
                    },
                    modifier = Modifier.semantics { selected = chosen },
                )
            }
        }
    }
}

@Composable
private fun OverflowMenu(trashCount: Int, onImport: () -> Unit, onOpenTrash: () -> Unit) {
    val colors = FrameflowTheme.colors
    var open by remember { mutableStateOf(false) }
    Box {
        FfIconButton(FfIcons.More, stringResource(R.string.projects_more), onClick = { open = true })
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            containerColor = colors.surface2,
            shape = FrameflowTheme.shapes.medium,
        ) {
            MenuItem(FfIcons.FileOpen, stringResource(R.string.projects_menu_import)) {
                open = false
                onImport()
            }
            MenuItem(FfIcons.Delete, stringResource(R.string.projects_menu_trash), count = trashCount) {
                open = false
                onOpenTrash()
            }
        }
    }
}

@Composable
private fun MenuItem(icon: FfIcon, text: String, count: Int = 0, onClick: () -> Unit) {
    val colors = FrameflowTheme.colors
    DropdownMenuItem(
        text = { Text(text, style = FrameflowTheme.typography.body, color = colors.textPrimary) },
        leadingIcon = { FfIconImage(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = colors.textSecondary) },
        trailingIcon = if (count > 0) {
            { Text(count.toString(), style = FrameflowTheme.typography.numeric, color = colors.textTertiary) }
        } else {
            null
        },
        onClick = onClick,
    )
}

private val ProjectFilter.label: Int
    get() = when (this) {
        ProjectFilter.ALL -> R.string.projects_filter_all
        ProjectFilter.VIDEO -> R.string.projects_filter_video
        ProjectFilter.PHOTO -> R.string.projects_filter_photo
        ProjectFilter.DRAFTS -> R.string.projects_filter_drafts
    }

private val ProjectSort.label: Int
    get() = when (this) {
        ProjectSort.LAST_EDITED -> R.string.projects_sort_last_edited
        ProjectSort.NAME -> R.string.projects_sort_name
        ProjectSort.CREATED -> R.string.projects_sort_created
        ProjectSort.DURATION -> R.string.projects_sort_duration
    }

private fun ProjectsMessage.text(resources: Resources): String = when (this) {
    ProjectsMessage.Duplicated -> resources.getString(R.string.projects_message_duplicated)
    ProjectsMessage.Exported -> resources.getString(R.string.projects_message_exported)
    ProjectsMessage.ExportFailed -> resources.getString(R.string.projects_message_export_failed)
    ProjectsMessage.ExportFailedPartial -> resources.getString(R.string.projects_message_export_partial)
    ProjectsMessage.NotAProjectFile -> resources.getString(R.string.projects_message_not_a_project)
    ProjectsMessage.DamagedProjectFile -> resources.getString(R.string.projects_message_damaged)
    ProjectsMessage.ImportFailed -> resources.getString(R.string.projects_message_import_failed)
    ProjectsMessage.ProjectUnavailable -> resources.getString(R.string.projects_message_unavailable)
    ProjectsMessage.ActionFailed -> resources.getString(R.string.projects_message_failed)
}
