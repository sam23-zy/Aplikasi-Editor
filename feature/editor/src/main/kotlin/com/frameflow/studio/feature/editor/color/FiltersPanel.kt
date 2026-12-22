package com.frameflow.studio.feature.editor.color

import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.data.looks.SavedLut
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.component.FfConfirmDialog
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.color.BuiltInLooks
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.ColorPreset
import com.frameflow.studio.core.model.FilterChoice
import com.frameflow.studio.feature.editor.MenuItem
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.ToolPanel

/** What the Filters panel shows: the grade it changes, the user's own looks and presets, and a picture of each. */
@Immutable
internal data class FiltersUi(
    val grade: ColorGrade,
    /** The picture coloured by each look, by [LookKeys] key; a look without one shows a blank tile. */
    val thumbnails: Map<String, ImageBitmap>,
    val luts: List<SavedLut>,
    val presets: List<ColorPreset>,
    /** [grade]'s look cannot be found on this device, so it renders without it. */
    val missingLook: Boolean,
)

/** The keys that name each tile of the Filters panel, and its thumbnail. */
internal object LookKeys {
    const val NONE = "none"
    private const val PRESET_PREFIX = "preset:"

    fun preset(id: String) = PRESET_PREFIX + id

    fun lut(id: String) = FilterChoice.LUT_PREFIX + id

    fun builtin(name: String) = FilterChoice.BUILTIN_PREFIX + name
}

/**
 * The looks, None first, then saved presets, imported looks and FRAMEFLOW's own. A look applies at
 * 100% and shows its intensity, which commits on release; a preset applies its whole grade. An
 * imported look or a preset is renamed or deleted from its long-press menu.
 */
@Composable
internal fun FiltersPanel(
    state: FiltersUi,
    onCommit: (ColorGrade) -> Unit,
    onImport: () -> Unit,
    onSavePreset: (String) -> Unit,
    onRenameLut: (id: String, name: String) -> Unit,
    onDeleteLut: (id: String) -> Unit,
    onRenamePreset: (id: String, name: String) -> Unit,
    onDeletePreset: (id: String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    onPreview: (ColorGrade) -> Unit = {},
) {
    // Dragged but not yet in the project; dropped when the project's grade changes.
    var pending by remember(state.grade) { mutableStateOf<ColorGrade?>(null) }
    val shown = pending ?: state.grade
    var naming by rememberSaveable { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Tile?>(null) }
    var deleting by remember { mutableStateOf<Tile?>(null) }

    val tiles = tilesOf(state)
    val selectedKey = selectedKeyOf(shown, state)
    val apply: (Tile) -> Unit = { tile ->
        val next = when (tile.kind) {
            TileKind.NONE -> shown.copy(filter = null)
            TileKind.PRESET -> state.presets.first { it.id == tile.id }.grade
            TileKind.LUT, TileKind.BUILTIN ->
                if (shown.filter?.id == tile.key) shown else shown.copy(filter = FilterChoice(tile.key, 1f))
        }
        if (next != state.grade) {
            pending = next
            onCommit(next)
        }
    }

    ToolPanel(title = stringResource(R.string.editor_tool_filters), onDone = onClose, modifier = modifier) {
        if (state.missingLook) {
            MissingLook(onRemove = {
                val next = shown.copy(filter = null)
                pending = next
                onCommit(next)
            })
        }
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(end = FrameflowTheme.spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.sm),
        ) {
            items(tiles, key = { it.key }) { tile ->
                LookTile(
                    tile = tile,
                    thumbnail = state.thumbnails[tile.key],
                    selected = tile.key == selectedKey,
                    onClick = { apply(tile) },
                    onRename = { renaming = tile },
                    onDelete = { deleting = tile },
                )
            }
        }
        val filter = shown.filter
        if (filter != null && !state.missingLook) {
            AmountRow(
                label = stringResource(R.string.editor_filters_intensity),
                value = filter.intensity,
                range = 0f..1f,
                onChange = { value ->
                    val next = shown.copy(filter = filter.copy(intensity = value))
                    pending = next
                    onPreview(next)
                },
                onFinished = {
                    val next = pending ?: state.grade
                    if (next != state.grade) onCommit(next)
                },
                showLabel = true,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.sm)) {
            FfButton(
                text = stringResource(R.string.editor_filters_import),
                onClick = onImport,
                style = FfButtonStyle.Secondary,
                icon = FfIcons.FileOpen,
                compact = true,
            )
            FfButton(
                text = stringResource(R.string.editor_filters_save_preset),
                onClick = { naming = true },
                style = FfButtonStyle.Secondary,
                icon = FfIcons.SavePreset,
                enabled = !shown.isIdentity,
                compact = true,
            )
        }
    }

    if (naming) {
        NameDialog(
            title = stringResource(R.string.editor_filters_preset_name),
            initial = "",
            onConfirm = { name ->
                naming = false
                onSavePreset(name)
            },
            onDismiss = { naming = false },
        )
    }
    renaming?.let { tile ->
        NameDialog(
            title = stringResource(if (tile.kind == TileKind.LUT) R.string.editor_filters_rename_lut else R.string.editor_filters_rename_preset),
            initial = tile.name,
            onConfirm = { name ->
                renaming = null
                if (tile.kind == TileKind.LUT) onRenameLut(tile.id, name) else onRenamePreset(tile.id, name)
            },
            onDismiss = { renaming = null },
        )
    }
    deleting?.let { tile ->
        val lut = tile.kind == TileKind.LUT
        FfConfirmDialog(
            title = stringResource(if (lut) R.string.editor_filters_delete_lut else R.string.editor_filters_delete_preset),
            message = stringResource(if (lut) R.string.editor_filters_delete_lut_message else R.string.editor_filters_delete_preset_message),
            confirmLabel = stringResource(R.string.editor_tool_delete),
            dismissLabel = stringResource(R.string.editor_cancel),
            onConfirm = {
                deleting = null
                if (lut) onDeleteLut(tile.id) else onDeletePreset(tile.id)
            },
            onDismiss = { deleting = null },
            destructive = true,
        )
    }
}

private enum class TileKind { NONE, PRESET, LUT, BUILTIN }

/** One look on offer; [id] is the preset's or imported look's own id. */
@Immutable
private data class Tile(val key: String, val name: String, val kind: TileKind, val id: String = "")

@Composable
private fun tilesOf(state: FiltersUi): List<Tile> {
    val none = stringResource(R.string.editor_filters_none)
    val builtIns = BuiltInLooks.names.map { name -> Tile(LookKeys.builtin(name), stringResource(lookLabel(name)), TileKind.BUILTIN) }
    return remember(state.presets, state.luts, none, builtIns) {
        buildList {
            add(Tile(LookKeys.NONE, none, TileKind.NONE))
            state.presets.forEach { add(Tile(LookKeys.preset(it.id), it.name, TileKind.PRESET, it.id)) }
            state.luts.forEach { add(Tile(LookKeys.lut(it.id), it.name, TileKind.LUT, it.id)) }
            addAll(builtIns)
        }
    }
}

/** The tile that shows [grade]: a preset it matches, else its look, else None. */
private fun selectedKeyOf(grade: ColorGrade, state: FiltersUi): String? {
    state.presets.firstOrNull { it.grade == grade }?.let { return LookKeys.preset(it.id) }
    val filter = grade.filter ?: return LookKeys.NONE
    return filter.id
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LookTile(
    tile: Tile,
    thumbnail: ImageBitmap?,
    selected: Boolean,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = FrameflowTheme.colors
    val spacing = FrameflowTheme.spacing
    val shape = FrameflowTheme.shapes.small
    val ownLook = tile.kind == TileKind.LUT || tile.kind == TileKind.PRESET
    var menuOpen by remember { mutableStateOf(false) }
    val renameLabel = stringResource(R.string.editor_menu_rename)
    val deleteLabel = stringResource(R.string.editor_tool_delete)
    Box {
        Column(
            modifier = Modifier
                .width(TILE_SIZE)
                .testTag("look_${tile.key}")
                .clip(shape)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = if (ownLook) ({ menuOpen = true }) else null,
                    onLongClickLabel = if (ownLook) stringResource(R.string.editor_more) else null,
                )
                .semantics(mergeDescendants = true) {
                    role = Role.RadioButton
                    this.selected = selected
                    if (ownLook) {
                        customActions = listOf(
                            CustomAccessibilityAction(renameLabel) { onRename(); true },
                            CustomAccessibilityAction(deleteLabel) { onDelete(); true },
                        )
                    }
                },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            Box(
                Modifier
                    .size(TILE_SIZE)
                    .clip(shape)
                    .background(colors.surface2)
                    .border(2.dp, if (selected) colors.accent else Color.Transparent, shape),
                contentAlignment = Alignment.Center,
            ) {
                if (thumbnail != null) {
                    Image(
                        bitmap = thumbnail,
                        contentDescription = null,
                        modifier = Modifier
                            .padding(if (selected) 3.dp else 0.dp)
                            .size(TILE_SIZE)
                            .clip(shape),
                        contentScale = ContentScale.Crop,
                    )
                } else if (tile.kind == TileKind.NONE) {
                    FfIconImage(FfIcons.Close, contentDescription = null, modifier = Modifier.size(20.dp), tint = colors.textTertiary)
                }
            }
            Text(
                text = tile.name,
                style = FrameflowTheme.typography.caption,
                color = if (selected) colors.accentText else colors.textSecondary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        DropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            containerColor = colors.surface2,
            shape = FrameflowTheme.shapes.medium,
        ) {
            MenuItem(FfIcons.Edit, renameLabel) {
                menuOpen = false
                onRename()
            }
            MenuItem(FfIcons.Delete, deleteLabel) {
                menuOpen = false
                onDelete()
            }
        }
    }
}

@Composable
private fun MissingLook(onRemove: () -> Unit) {
    val colors = FrameflowTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.sm),
    ) {
        FfIconImage(FfIcons.Warning, contentDescription = null, modifier = Modifier.size(20.dp), tint = colors.textSecondary)
        Text(
            text = stringResource(R.string.editor_filters_missing),
            modifier = Modifier.weight(1f),
            style = FrameflowTheme.typography.bodySmall,
            color = colors.textSecondary,
        )
        FfButton(text = stringResource(R.string.editor_filters_remove), onClick = onRemove, style = FfButtonStyle.Ghost, compact = true)
    }
}

/** The name FRAMEFLOW gives the built-in look [name]. */
@StringRes
internal fun lookLabel(name: String): Int = when (name) {
    "vivid" -> R.string.editor_look_vivid
    "warm" -> R.string.editor_look_warm
    "cool" -> R.string.editor_look_cool
    "film" -> R.string.editor_look_film
    "fade" -> R.string.editor_look_fade
    "mono" -> R.string.editor_look_mono
    "noir" -> R.string.editor_look_noir
    "teal_orange" -> R.string.editor_look_teal_orange
    "vintage" -> R.string.editor_look_vintage
    "pastel" -> R.string.editor_look_pastel
    "dusk" -> R.string.editor_look_dusk
    "matte" -> R.string.editor_look_matte
    else -> R.string.editor_filters_unknown
}

private val TILE_SIZE = 64.dp
