package com.frameflow.studio.feature.editor.captions

import android.graphics.Typeface
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLengthReject
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.data.fonts.UserFont
import com.frameflow.studio.core.designsystem.component.FfChoiceDialog
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.CaptionStyle
import com.frameflow.studio.core.model.TextClip
import com.frameflow.studio.feature.editor.EditorActions
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.ToolButton
import com.frameflow.studio.feature.editor.ToolPanel
import com.frameflow.studio.feature.editor.lengthLabel
import java.util.Locale

/**
 * The Captions panel: the caption track's [cues] in time order, the [selectedId] cue the buttons
 * act on, whether a cue can be added at the playhead, and the track's look with the fonts it can use.
 */
@Immutable
data class CaptionsUi(
    val cues: List<TextClip>,
    val selectedId: String?,
    /** The playhead is not inside a cue, and there is room before the next one. */
    val canAdd: Boolean,
    val style: CaptionStyle,
    /** The project's length: cues from here on are kept but not played. */
    val projectUs: Long,
    val fonts: List<UserFont>,
    /** The captions' font is neither the phone's nor one imported here: they show in Sans. */
    val missingFont: Boolean,
    /** The typefaces font names are shown in, by font id, once read. */
    val faces: Map<String, Typeface> = emptyMap(),
)

/** An SRT file of [incoming] cues read while the project has [existing]: Replace or Add? */
@Immutable
data class CaptionImportUi(val incoming: Int, val existing: Int)

/**
 * The cues with their times, the one on screen at [playheadUs] marked and kept in view. Tapping a
 * cue goes to it and edits its words in place, kept on Done or when the field is left; a cue just
 * added opens that way, its word selected to type over. Under the list: Add, Delete, Set start,
 * Set end, the shifts of every cue, Style, Import SRT and Export SRT.
 */
@Composable
internal fun CaptionsPanel(captions: CaptionsUi, playheadUs: Long, actions: EditorActions, modifier: Modifier = Modifier) {
    var styling by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    // The cues there were as Add was tapped, until the editor selects the one it added.
    var addingFrom by remember { mutableStateOf<Set<String>?>(null) }
    var addedId by remember { mutableStateOf<String?>(null) }
    val hasCues = captions.cues.isNotEmpty()
    // With no cues (undone, say) there is nothing to style: the list comes back, and stays.
    LaunchedEffect(hasCues) { if (!hasCues) styling = false }
    LaunchedEffect(captions.selectedId, captions.cues) {
        val before = addingFrom ?: return@LaunchedEffect
        val added = captions.selectedId?.takeIf { id -> id !in before && captions.cues.any { it.id == id } } ?: return@LaunchedEffect
        addingFrom = null
        addedId = added
        editingId = added
    }
    if (styling && hasCues) {
        CaptionStylePanel(captions, actions, onBack = { styling = false }, modifier = modifier)
        return
    }
    ToolPanel(title = stringResource(R.string.editor_tool_captions), onDone = { actions.openTool(null) }, modifier = modifier) {
        CueList(
            captions = captions,
            playheadUs = playheadUs,
            editingId = editingId,
            addedId = addedId,
            onEdit = { id ->
                editingId = id
                if (id != addedId) addedId = null
            },
            // The field left may be one another cue's has already replaced.
            onEditDone = { id ->
                if (editingId == id) {
                    editingId = null
                    addedId = null
                }
            },
            actions = actions,
        )
        CaptionButtons(
            captions = captions,
            actions = actions,
            onAdd = {
                addingFrom = captions.cues.mapTo(HashSet()) { it.id }
                actions.addCaption()
            },
            onStyle = { styling = true },
        )
    }
}

/** Asks whether the file's cues replace the project's captions or join them; null is neither. */
@Composable
internal fun CaptionImportDialog(ask: CaptionImportUi, onAnswer: (Boolean?) -> Unit) {
    val incoming = pluralStringResource(R.plurals.editor_caption_import_incoming, ask.incoming, ask.incoming)
    val existing = pluralStringResource(R.plurals.editor_caption_import_existing, ask.existing, ask.existing)
    FfChoiceDialog(
        title = stringResource(R.string.editor_caption_import_title),
        message = "$incoming $existing",
        primaryLabel = stringResource(R.string.editor_caption_replace),
        secondaryLabel = stringResource(R.string.editor_caption_add_to),
        dismissLabel = stringResource(R.string.editor_cancel),
        onPrimary = { onAnswer(true) },
        onSecondary = { onAnswer(false) },
        onDismiss = { onAnswer(null) },
    )
}

/** The cues, cue [editingId] as a field; [addedId] was just added and opens with its word selected. */
@Composable
private fun CueList(
    captions: CaptionsUi,
    playheadUs: Long,
    editingId: String?,
    addedId: String?,
    onEdit: (String) -> Unit,
    onEditDone: (String) -> Unit,
    actions: EditorActions,
) {
    val cues = captions.cues
    if (cues.isEmpty()) {
        Text(
            text = stringResource(R.string.editor_captions_empty),
            modifier = Modifier.padding(vertical = FrameflowTheme.spacing.md),
            style = FrameflowTheme.typography.bodySmall,
            color = FrameflowTheme.colors.textSecondary,
        )
        return
    }
    val playing = remember(cues, playheadUs) { cues.indexOfFirst { playheadUs >= it.startUs && playheadUs < it.endUs } }
    val list = rememberLazyListState()
    // The cue on screen is kept in view as the video plays or the playhead moves, with the one
    // before it above it for context.
    LaunchedEffect(playing) {
        if (playing < 0) return@LaunchedEffect
        val shown = list.layoutInfo.visibleItemsInfo
        val whole = shown.any { it.index == playing && it.offset >= 0 && it.offset + it.size <= list.layoutInfo.viewportEndOffset }
        if (!whole) list.animateScrollToItem((playing - 1).coerceAtLeast(0))
    }
    LazyColumn(
        state = list,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = LIST_MAX_HEIGHT),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        itemsIndexed(cues, key = { _, cue -> cue.id }) { index, cue ->
            CueRow(
                index = index,
                cue = cue,
                onScreen = index == playing,
                selected = cue.id == captions.selectedId,
                pastEnd = cue.startUs >= captions.projectUs,
                editing = cue.id == editingId,
                selectAll = cue.id == addedId,
                onTap = {
                    actions.selectCaption(cue.id)
                    onEdit(cue.id)
                },
                onWords = { words -> if (words != cue.text) actions.setCaptionText(cue.id, words) },
                onDone = { onEditDone(cue.id) },
            )
        }
    }
}

@Composable
private fun CueRow(
    index: Int,
    cue: TextClip,
    onScreen: Boolean,
    selected: Boolean,
    pastEnd: Boolean,
    editing: Boolean,
    selectAll: Boolean,
    onTap: () -> Unit,
    onWords: (String) -> Unit,
    onDone: () -> Unit,
) {
    val colors = FrameflowTheme.colors
    val shape = FrameflowTheme.shapes.small
    val onScreenLabel = stringResource(R.string.editor_caption_on_screen)
    val times = stringResource(R.string.editor_caption_times, cueTimeLabel(cue.startUs), cueTimeLabel(cue.endUs))
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("cue_$index")
            .clip(shape)
            .background(if (onScreen) colors.surface2 else Color.Transparent)
            .border(1.dp, if (selected) colors.textSecondary else Color.Transparent, shape)
            .then(if (editing) Modifier else Modifier.clickable(onClickLabel = stringResource(R.string.editor_text_tab_edit), onClick = onTap))
            .semantics(mergeDescendants = !editing) {
                this.selected = selected
                if (onScreen) stateDescription = onScreenLabel
            }
            .padding(horizontal = FrameflowTheme.spacing.sm, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = times,
            style = FrameflowTheme.typography.numeric,
            color = if (onScreen) colors.textPrimary else colors.textSecondary,
            maxLines = 1,
        )
        if (editing) {
            CueField(cue, selectAll, onWords, onDone)
        } else {
            Text(
                text = cue.text,
                style = FrameflowTheme.typography.body,
                color = if (pastEnd) colors.textTertiary else colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * The cue's words, typed in place, with the cursor at their end or, with [selectAll], all of them
 * selected. They are kept on Done, or when the field is left, not as they are typed.
 */
@Composable
private fun CueField(cue: TextClip, selectAll: Boolean, onWords: (String) -> Unit, onDone: () -> Unit) {
    val colors = FrameflowTheme.colors
    val field = remember(cue.id) { TextFieldState(cue.text, if (selectAll) TextRange(0, cue.text.length) else TextRange(cue.text.length)) }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keep by rememberUpdatedState(onWords)
    val label = stringResource(R.string.editor_caption_words)
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(field) { focus.requestFocus() }
    BasicTextField(
        state = field,
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focus)
            .onFocusChanged { state ->
                if (focused && !state.isFocused) {
                    keep(field.text.toString())
                    onDone()
                }
                focused = state.isFocused
            }
            .testTag("cue_words")
            .semantics { contentDescription = label },
        // Characters, not letters: never more than a cue keeps, which counts letters.
        inputTransformation = InputTransformation.maxLengthReject(TextClip.MAX_CUE_TEXT),
        lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 1, maxHeightInLines = 3),
        textStyle = FrameflowTheme.typography.body.copy(color = colors.textPrimary),
        cursorBrush = SolidColor(colors.textPrimary),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        onKeyboardAction = {
            keep(field.text.toString())
            focused = false
            focusManager.clearFocus()
            onDone()
        },
    )
}

/** Auto captions, Add, Delete, Set start, Set end, the shifts, Style, Import and Export, scrolling sideways when they do not fit. */
@Composable
private fun CaptionButtons(captions: CaptionsUi, actions: EditorActions, onAdd: () -> Unit, onStyle: () -> Unit) {
    val selected = captions.selectedId?.takeIf { id -> captions.cues.any { it.id == id } }
    val hasCues = captions.cues.isNotEmpty()
    val step = lengthLabel(SHIFT_US)
    val earlier = stringResource(R.string.editor_caption_earlier, step)
    val later = stringResource(R.string.editor_caption_later, step)
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.xs),
    ) {
        ToolButton(
            icon = FfIcons.SpeechToText,
            label = stringResource(R.string.editor_auto_captions),
            onClick = actions::openAutoCaptions,
            modifier = Modifier.testTag("caption_auto"),
        )
        ToolButton(
            icon = FfIcons.Add,
            label = stringResource(R.string.editor_caption_add),
            onClick = onAdd,
            modifier = Modifier.testTag("caption_add"),
            enabled = captions.canAdd,
        )
        ToolButton(
            icon = FfIcons.Delete,
            label = stringResource(R.string.editor_tool_delete),
            onClick = { selected?.let(actions::deleteCaption) },
            modifier = Modifier.testTag("caption_delete"),
            enabled = selected != null,
        )
        ToolButton(
            icon = FfIcons.SetStart,
            label = stringResource(R.string.editor_caption_set_start),
            onClick = { selected?.let(actions::setCaptionStart) },
            modifier = Modifier.testTag("caption_start"),
            enabled = selected != null,
        )
        ToolButton(
            icon = FfIcons.SetEnd,
            label = stringResource(R.string.editor_caption_set_end),
            onClick = { selected?.let(actions::setCaptionEnd) },
            modifier = Modifier.testTag("caption_end"),
            enabled = selected != null,
        )
        ToolButton(
            icon = FfIcons.ShiftEarlier,
            label = "−$step",
            onClick = { actions.shiftCaptions(-SHIFT_US) },
            modifier = Modifier
                .testTag("caption_shift_back")
                .semantics { contentDescription = earlier },
            // The first cue never goes before the start.
            enabled = captions.cues.firstOrNull()?.let { it.startUs > 0 } == true,
        )
        ToolButton(
            icon = FfIcons.ShiftLater,
            label = "+$step",
            onClick = { actions.shiftCaptions(SHIFT_US) },
            modifier = Modifier
                .testTag("caption_shift_forward")
                .semantics { contentDescription = later },
            enabled = hasCues,
        )
        ToolButton(
            icon = FfIcons.TextStyle,
            label = stringResource(R.string.editor_caption_style),
            onClick = onStyle,
            modifier = Modifier.testTag("caption_style"),
            enabled = hasCues,
        )
        ToolButton(
            icon = FfIcons.ImportFile,
            label = stringResource(R.string.editor_caption_import),
            onClick = actions::importSrt,
            modifier = Modifier.testTag("caption_import"),
        )
        ToolButton(
            icon = FfIcons.Export,
            label = stringResource(R.string.editor_caption_export),
            onClick = actions::exportSrt,
            modifier = Modifier.testTag("caption_export"),
            enabled = captions.cues.any { it.startUs < captions.projectUs },
        )
    }
}

/** A cue's time as `m:ss.t`, or `h:mm:ss.t` from an hour, in tenths of a second. */
internal fun cueTimeLabel(us: Long): String {
    val tenths = us.coerceAtLeast(0) / 100_000
    val seconds = tenths / 10
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    return if (hours > 0) {
        String.format(Locale.ROOT, "%d:%02d:%02d.%d", hours, minutes, seconds % 60, tenths % 10)
    } else {
        String.format(Locale.ROOT, "%d:%02d.%d", minutes, seconds % 60, tenths % 10)
    }
}

/** About four cues show; the rest scroll, so the preview keeps its room. */
private val LIST_MAX_HEIGHT = 176.dp

/** How far −0.1 s and +0.1 s move every cue. */
private const val SHIFT_US = 100_000L
