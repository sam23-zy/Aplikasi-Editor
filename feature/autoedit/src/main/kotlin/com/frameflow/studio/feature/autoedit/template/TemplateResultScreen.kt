package com.frameflow.studio.feature.autoedit.template

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import com.frameflow.studio.core.autoedit.plan.MusicChoice
import com.frameflow.studio.core.designsystem.component.FfEmptyState
import com.frameflow.studio.core.designsystem.component.FfSnackbarHost
import com.frameflow.studio.core.designsystem.component.FfSpinner
import com.frameflow.studio.core.designsystem.component.FfTopBar
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.thumbnail.VideoFrameRequest
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.ui.MediaThumbnail
import com.frameflow.studio.feature.autoedit.AutoEditStage
import com.frameflow.studio.feature.autoedit.EditPreview
import com.frameflow.studio.feature.autoedit.KeepScreenOnWhile
import com.frameflow.studio.feature.autoedit.LookingProgress
import com.frameflow.studio.feature.autoedit.MusicStatus
import com.frameflow.studio.feature.autoedit.OptionRow
import com.frameflow.studio.feature.autoedit.PlaybackBar
import com.frameflow.studio.feature.autoedit.R
import com.frameflow.studio.feature.autoedit.SaveButtons
import java.text.NumberFormat
import kotlinx.coroutines.launch

/** What the template result screen asks of its view model. */
internal data class TemplateResultActions(
    val onBack: () -> Unit,
    val setScale: (Float) -> Unit,
    val setText: (index: Int, text: String) -> Unit,
    val setMusic: (MusicChoice) -> Unit,
    val pickFromPhone: () -> Unit,
    val replaceSlot: (slot: Int) -> Unit,
    val togglePlay: () -> Unit,
    val seekTo: (Long) -> Unit,
    val edit: (fallbackName: String) -> Unit,
    val export: (fallbackName: String) -> Unit,
)

/** The template filled with the person's media (design §9): its state, its one-off effects and its messages. */
@Composable
internal fun TemplateResultScreen(
    viewModel: TemplateResultViewModel,
    onBack: () -> Unit,
    onReplaceSlot: (slot: Int) -> Unit,
    onPickMusic: () -> Unit,
    onOpenEditor: (projectId: String) -> Unit,
    onOpenExport: (projectId: String) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val player by viewModel.player.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val messages = TemplateMessage.entries.associateWith { message -> message.text?.let { stringResource(it) } }
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is TemplateResultEffect.PickForSlot -> onReplaceSlot(effect.slot)
                TemplateResultEffect.PickMusic -> onPickMusic()
                is TemplateResultEffect.OpenEditor -> onOpenEditor(effect.projectId)
                is TemplateResultEffect.OpenExport -> onOpenExport(effect.projectId)
                // Shown aside, so a message never holds up what comes after it.
                is TemplateResultEffect.ShowMessage -> messages[effect.message]?.let { text -> scope.launch { snackbar.showSnackbar(text) } }
            }
        }
    }
    LifecycleStartEffect(viewModel) {
        viewModel.onStart()
        onStopOrDispose { viewModel.onStop() }
    }
    KeepScreenOnWhile(state.isPlaying, LocalView.current)
    val actions = remember(viewModel, onBack) {
        TemplateResultActions(
            onBack = onBack,
            setScale = viewModel::setScale,
            setText = viewModel::setText,
            setMusic = viewModel::setMusic,
            pickFromPhone = viewModel::pickFromPhone,
            replaceSlot = viewModel::replaceSlot,
            togglePlay = viewModel::togglePlay,
            seekTo = viewModel::seekTo,
            edit = viewModel::edit,
            export = viewModel::export,
        )
    }
    Box(Modifier.fillMaxSize()) {
        TemplateResultContent(state = state, player = player, actions = actions)
        FfSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 80.dp))
    }
}

/**
 * The template's name over its preview, then its slots in order, numbered, a tap on one to replace
 * its media; the texts, music and length rows; "15 s · 8 clips"; and Edit and Export. While the
 * media is looked at it shows how far it has got; when none can fill the template, or the template
 * is gone, it says so and offers Back.
 */
@Composable
internal fun TemplateResultContent(state: TemplateResultUiState, player: Player?, actions: TemplateResultActions) {
    var sheet by rememberSaveable { mutableStateOf<ResultSheet?>(null) }
    Column(
        Modifier
            .fillMaxSize()
            .background(FrameflowTheme.colors.canvas),
    ) {
        FfTopBar(title = state.name, onBack = actions.onBack)
        when (val stage = state.stage) {
            is AutoEditStage.Looking -> LookingProgress(stage.done, stage.total, onCancel = actions.onBack)
            AutoEditStage.NothingReadable -> FfEmptyState(
                icon = if (state.missing) FfIcons.Templates else FfIcons.Warning,
                title = stringResource(if (state.missing) R.string.template_missing else R.string.template_result_nothing),
                message = if (state.missing) null else stringResource(R.string.template_result_nothing_body),
                actionLabel = stringResource(R.string.template_back),
                onAction = actions.onBack,
                modifier = Modifier.fillMaxSize(),
            )
            AutoEditStage.Ready -> Ready(state, player, actions, onOpen = { sheet = it })
        }
    }
    if (state.stage == AutoEditStage.Ready) ResultSheets(sheet, state, actions, onDismiss = { sheet = null })
}

@Composable
private fun Ready(state: TemplateResultUiState, player: Player?, actions: TemplateResultActions, onOpen: (ResultSheet) -> Unit) {
    val spacing = FrameflowTheme.spacing
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // The preview keeps its place above the slots and rows, so every change is seen as it plays.
        val previewHeight = maxHeight * PREVIEW_SHARE
        Column(Modifier.fillMaxSize()) {
            EditPreview(
                frame = state.frame,
                player = player,
                isPlaying = state.isPlaying,
                waiting = state.musicStatus == MusicStatus.PREPARING || state.musicStatus == MusicStatus.FINDING_BEAT,
                onTogglePlay = actions.togglePlay,
                modifier = Modifier.fillMaxWidth().height(previewHeight),
            )
            Spacer(Modifier.height(spacing.sm))
            PlaybackBar(state.positionUs, state.durationUs, actions.seekTo)
            Text(
                text = summary(state),
                modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.screen),
                style = FrameflowTheme.typography.bodySmall,
                color = FrameflowTheme.colors.textSecondary,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(spacing.md))
            SlotStrip(state.slots, state.replacing, actions.replaceSlot)
            Spacer(Modifier.height(spacing.sm))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                if (state.texts.isNotEmpty()) {
                    OptionRow(stringResource(R.string.template_result_texts), textsValue(state.texts), "result_texts") {
                        onOpen(ResultSheet.TEXTS)
                    }
                }
                OptionRow(
                    title = stringResource(R.string.auto_edit_music),
                    value = musicValue(state),
                    tag = "result_music",
                    note = musicNote(state.musicStatus)?.let { stringResource(it) },
                    onClick = { onOpen(ResultSheet.MUSIC) },
                )
                OptionRow(stringResource(R.string.auto_edit_duration), scaleLabel(state.scale, state.durationUs), "result_duration") {
                    onOpen(ResultSheet.DURATION)
                }
            }
            val fallback = stringResource(R.string.template_result_fallback_name)
            // Nothing is saved while a slot's new media is still being looked at, or with no clips at all.
            SaveButtons(
                saving = state.saving,
                onEdit = { actions.edit(fallback) },
                onExport = { actions.export(fallback) },
                ready = state.clipCount > 0 && state.replacing.isEmpty(),
            )
        }
    }
}

/** The template's slots in the order they play: the person's clips, numbered, and the template's own cards. */
@Composable
private fun SlotStrip(slots: List<SlotThumb>, replacing: Set<Int>, onReplace: (slot: Int) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = FrameflowTheme.spacing.screen)
            .testTag("template_slots"),
        horizontalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.sm),
    ) {
        slots.forEach { slot -> SlotTile(slot, replacing = slot.slot in replacing, onReplace = onReplace) }
    }
}

/** One slot: its picture, its number for a clip, and a spinner while its new media is looked at. A card cannot be tapped. */
@Composable
private fun SlotTile(slot: SlotThumb, replacing: Boolean, onReplace: (slot: Int) -> Unit) {
    val colors = FrameflowTheme.colors
    val label = stringResource(if (slot.replaceable) R.string.template_result_slot else R.string.template_result_card, slot.number)
    val replaceLabel = stringResource(R.string.template_result_replace, slot.number)
    val tap = if (slot.replaceable) {
        Modifier.clickable(enabled = !replacing, onClickLabel = replaceLabel, role = Role.Button) { onReplace(slot.slot) }
    } else {
        Modifier
    }
    Box(
        Modifier
            .size(SLOT_SIZE)
            .clip(FrameflowTheme.shapes.small)
            .background(colors.surface2)
            .then(tap)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        SlotPicture(slot)
        if (slot.replaceable) {
            Text(
                text = slot.number.toString(),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(3.dp)
                    .background(colors.canvas.copy(alpha = 0.72f), CircleShape)
                    .padding(horizontal = 5.dp)
                    .clearAndSetSemantics {},
                style = FrameflowTheme.typography.caption,
                color = colors.textPrimary,
            )
        }
        if (replacing) {
            Box(Modifier.matchParentSize().background(colors.canvas.copy(alpha = 0.6f)))
            FfSpinner(Modifier.testTag("template_slot_progress_${slot.slot}"), size = 20.dp)
        }
    }
}

/** A video at the frame its footage starts on, a photo or card as it is, or a plus where nothing fills the slot. */
@Composable
private fun SlotPicture(slot: SlotThumb) {
    val uri = slot.uri
    val sizePx = with(LocalDensity.current) { SLOT_SIZE.roundToPx() }
    when {
        uri == null -> FfIconImage(FfIcons.Add, contentDescription = null, modifier = Modifier.size(20.dp), tint = FrameflowTheme.colors.textTertiary)
        slot.isVideo -> {
            val request = remember(uri, slot.atUs, sizePx) { VideoFrameRequest(uri, slot.atUs, sizePx, sizePx) }
            AsyncImage(model = request, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        else -> MediaThumbnail(uri = uri, kind = MediaKind.IMAGE, modifier = Modifier.fillMaxSize(), sizePx = sizePx)
    }
}

/** One text shows its words ("Lisbon", or None when left blank); more say how many there are. */
@Composable
private fun textsValue(texts: List<TextEntry>): String = if (texts.size == 1) {
    texts.single().value.trim().ifBlank { stringResource(R.string.auto_edit_none) }
} else {
    pluralStringResource(R.plurals.template_result_text_count, texts.size, texts.size)
}

/** The music's name, or No music when there is none or it could not be made. */
@Composable
private fun musicValue(state: TemplateResultUiState): String {
    val none = stringResource(R.string.template_result_no_music)
    if (state.music == MusicChoice.None || state.musicStatus == MusicStatus.FAILED) return none
    return state.musicName ?: none
}

/** What the music row adds under its name: the music on its way, or failed. */
private fun musicNote(status: MusicStatus): Int? = when (status) {
    MusicStatus.PREPARING -> R.string.auto_edit_preparing_music
    MusicStatus.FINDING_BEAT -> R.string.auto_edit_finding_beat
    MusicStatus.FAILED -> R.string.auto_edit_music_failed
    MusicStatus.READY, MusicStatus.NONE -> null
}

/** "×1.5 · 23 s": the scale as the person's language writes numbers, and the length it gives. */
@Composable
internal fun scaleLabel(scale: Float, lengthUs: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    val number = remember(locale) { NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 2 } }
    return stringResource(R.string.template_result_scale, number.format(scale.toDouble()), stringResource(R.string.auto_edit_seconds, seconds(lengthUs)))
}

/** "15 s · 8 clips", with "· 2 left out" when some of the media found no place. */
@Composable
private fun summary(state: TemplateResultUiState): String {
    val length = stringResource(R.string.auto_edit_seconds, seconds(state.durationUs))
    val clips = pluralStringResource(R.plurals.auto_edit_clips, state.clipCount, state.clipCount)
    if (state.leftOut == 0) return stringResource(R.string.auto_edit_summary, length, clips)
    val leftOut = pluralStringResource(R.plurals.auto_edit_left_out, state.leftOut, state.leftOut)
    return stringResource(R.string.auto_edit_summary_left_out, length, clips, leftOut)
}

/** A length to the nearest second: never 0 for an edit that has any, 0 for one that has none. */
private fun seconds(lengthUs: Long): Int = if (lengthUs <= 0) 0 else ((lengthUs + 500_000) / 1_000_000).coerceAtLeast(1).toInt()

/** What each message says; the template being gone is said by the screen itself, so it has none. */
private val TemplateMessage.text: Int?
    get() = when (this) {
        TemplateMessage.MUSIC_FAILED -> R.string.auto_edit_music_failed
        TemplateMessage.SAVE_FAILED -> R.string.auto_edit_save_failed
        TemplateMessage.CANNOT_USE -> R.string.template_message_cannot_use
        TemplateMessage.TOO_SHORT_FOR_SLOT -> R.string.template_message_too_short
        TemplateMessage.MISSING -> null
    }

/** How much of the screen's height the preview may take. */
private const val PREVIEW_SHARE = 0.4f

private val SLOT_SIZE = 56.dp
