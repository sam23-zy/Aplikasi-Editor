package com.frameflow.studio.feature.templates

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.frameflow.studio.core.designsystem.component.FfBottomSheet
import com.frameflow.studio.core.designsystem.component.FfChip
import com.frameflow.studio.core.designsystem.component.FfConfirmDialog
import com.frameflow.studio.core.designsystem.component.FfSheetItem
import com.frameflow.studio.core.designsystem.component.FfTextFieldDialog
import com.frameflow.studio.core.designsystem.component.FfTopBar
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.Template
import com.frameflow.studio.core.model.TemplateCategory

@Composable
internal fun TemplatesScreen(viewModel: TemplatesViewModel, onOpenTemplate: (String) -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    TemplatesContent(
        state = state,
        onSelect = viewModel::select,
        onOpen = onOpenTemplate,
        onRename = viewModel::rename,
        onDelete = viewModel::delete,
        modifier = modifier,
    )
}

/**
 * The chips, then a two-column grid of posters. Tapping a poster opens its template; long-pressing a
 * saved one offers Rename and Delete, and a built-in one has no menu.
 */
@Composable
internal fun TemplatesContent(
    state: TemplatesUiState,
    onSelect: (TemplateChip) -> Unit,
    onOpen: (String) -> Unit,
    onRename: (id: String, name: String) -> Unit,
    onDelete: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = FrameflowTheme.spacing
    var menuFor by rememberSaveable { mutableStateOf<String?>(null) }
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    fun mine(id: String?) = state.posters.firstOrNull { it.id == id && it.mine }
    Column(
        modifier
            .fillMaxSize()
            .background(FrameflowTheme.colors.canvas)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
    ) {
        FfTopBar(title = stringResource(R.string.templates_title), large = true)
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = spacing.xs)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = spacing.screen)
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            state.chips.forEach { chip ->
                FfChip(text = stringResource(chip.label), selected = chip == state.selected, onClick = { onSelect(chip) })
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = spacing.screen, end = spacing.screen, top = spacing.md, bottom = spacing.xxl),
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
            verticalArrangement = Arrangement.spacedBy(spacing.lg),
        ) {
            items(state.posters, key = { it.id }) { poster ->
                PosterCard(
                    poster = poster,
                    face = state.faces[poster.fontId],
                    onOpen = { onOpen(poster.id) },
                    onMenu = if (poster.mine) ({ menuFor = poster.id }) else null,
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
    mine(menuFor)?.let { poster ->
        FfBottomSheet(onDismiss = { menuFor = null }, title = poster.name, subtitle = posterDetail(poster)) {
            FfSheetItem(
                text = stringResource(R.string.templates_rename),
                onClick = {
                    menuFor = null
                    renaming = poster.id
                },
                icon = FfIcons.Edit,
            )
            FfSheetItem(
                text = stringResource(R.string.templates_delete),
                onClick = {
                    menuFor = null
                    deleting = poster.id
                },
                icon = FfIcons.Delete,
                destructive = true,
            )
        }
    }
    mine(renaming)?.let { poster ->
        FfTextFieldDialog(
            title = stringResource(R.string.templates_rename_title),
            initialValue = poster.name,
            confirmLabel = stringResource(R.string.templates_save),
            dismissLabel = stringResource(R.string.templates_cancel),
            onConfirm = { name ->
                renaming = null
                onRename(poster.id, name)
            },
            onDismiss = { renaming = null },
            maxLength = Template.MAX_NAME,
            helper = stringResource(R.string.templates_name),
        )
    }
    mine(deleting)?.let { poster ->
        FfConfirmDialog(
            title = stringResource(R.string.templates_delete_title),
            message = stringResource(R.string.templates_delete_body, poster.name),
            confirmLabel = stringResource(R.string.templates_delete),
            dismissLabel = stringResource(R.string.templates_cancel),
            onConfirm = {
                deleting = null
                onDelete(poster.id)
            },
            onDismiss = { deleting = null },
            destructive = true,
        )
    }
}

@get:StringRes
private val TemplateChip.label: Int
    get() = when (this) {
        TemplateChip.Mine -> R.string.templates_mine
        is TemplateChip.Of -> when (category) {
            TemplateCategory.TRENDING -> R.string.templates_category_trending
            TemplateCategory.CINEMATIC -> R.string.templates_category_cinematic
            TemplateCategory.GAMING -> R.string.templates_category_gaming
            TemplateCategory.TRAVEL -> R.string.templates_category_travel
            TemplateCategory.SOCIAL -> R.string.templates_category_social_media
            TemplateCategory.BUSINESS -> R.string.templates_category_business
            TemplateCategory.PHOTOGRAPHY -> R.string.templates_category_photography
            TemplateCategory.BIRTHDAY -> R.string.templates_category_birthday
            TemplateCategory.SLIDESHOW -> R.string.templates_category_slideshow
            TemplateCategory.INTRO_OUTRO -> R.string.templates_category_intro_outro
        }
    }
