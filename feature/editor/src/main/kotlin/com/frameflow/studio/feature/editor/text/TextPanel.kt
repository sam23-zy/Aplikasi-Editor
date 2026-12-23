package com.frameflow.studio.feature.editor.text

import android.graphics.Typeface
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLengthReject
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.data.fonts.UserFont
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.component.FfChip
import com.frameflow.studio.core.designsystem.component.FfConfirmDialog
import com.frameflow.studio.core.designsystem.component.FfTabs
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.TextAlignment
import com.frameflow.studio.core.model.TextAnimation
import com.frameflow.studio.core.model.TextClip
import com.frameflow.studio.core.model.TextEnter
import com.frameflow.studio.core.model.TextExit
import com.frameflow.studio.core.model.TextLoop
import com.frameflow.studio.core.model.TextStyle
import com.frameflow.studio.feature.editor.ChipRow
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.SliderRow
import com.frameflow.studio.feature.editor.ToolPanel
import com.frameflow.studio.feature.editor.lengthLabel
import com.frameflow.studio.feature.editor.percentLabel
import com.frameflow.studio.feature.editor.rememberPending
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.flow.drop

/** The Text panel's tabs. */
enum class TextTab { EDIT, FONT, STYLE, ANIMATION }

/** The Text panel for a title: the [tab] on show, the user's [fonts] and whether the title's font is gone. */
@Immutable
data class TextPanelUi(
    val tab: TextTab,
    val text: TextClip,
    val fonts: List<UserFont>,
    /** The title's font is neither the phone's nor one imported here: it shows in Sans. */
    val missingFont: Boolean,
    /** The typefaces font names are shown in, by font id, once read. */
    val faces: Map<String, Typeface> = emptyMap(),
)

/**
 * Words, font, style and animation of a title. Words go to [onType] as they are typed; every
 * other choice to [onChange], a slider's on release, having been tried on the stage through
 * [onPreview] as it moved.
 */
@Composable
internal fun TextPanel(
    panel: TextPanelUi,
    onTab: (TextTab) -> Unit,
    onType: (String) -> Unit,
    onPreview: (TextClip?) -> Unit,
    onChange: (TextClip) -> Unit,
    onImportFont: () -> Unit,
    onDeleteFont: (String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tabs = listOf(
        stringResource(R.string.editor_text_tab_edit),
        stringResource(R.string.editor_text_tab_font),
        stringResource(R.string.editor_text_tab_style),
        stringResource(R.string.editor_text_tab_animation),
    )
    ToolPanel(title = stringResource(R.string.editor_tool_text), onDone = onDone, modifier = modifier) {
        FfTabs(titles = tabs, selected = panel.tab.ordinal, onSelect = { onTab(TextTab.entries[it]) })
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = TAB_MAX_HEIGHT)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.sm),
        ) {
            when (panel.tab) {
                TextTab.EDIT -> WordsField(panel.text, onType)
                TextTab.FONT -> FontTab(panel, onChange, onImportFont, onDeleteFont)
                TextTab.STYLE -> StyleTab(panel.text, onPreview, onChange)
                TextTab.ANIMATION -> AnimationTab(panel.text, onChange)
            }
        }
    }
}

/**
 * The words, typed straight into the title. The field keeps what is typed; the title's words
 * coming back are echoes of it, except when they changed elsewhere (an undo), which the field takes.
 */
@Composable
private fun WordsField(text: TextClip, onType: (String) -> Unit) {
    val colors = FrameflowTheme.colors
    val field = remember(text.id) { TextFieldState(text.text, TextRange(text.text.length)) }
    val echoes = remember(text.id) { Echoes() }
    val type by rememberUpdatedState(onType)
    val focus = remember { FocusRequester() }
    val label = stringResource(R.string.editor_text_words)
    LaunchedEffect(field) {
        focus.requestFocus()
        snapshotFlow { field.text.toString() }.drop(1).collect { words -> if (echoes.typed(words)) type(words) }
    }
    LaunchedEffect(field, text.text) { echoes.arrived(text.text, field) }
    BasicTextField(
        state = field,
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focus)
            .testTag("text_words")
            .semantics { contentDescription = label }
            .background(colors.surface1, FrameflowTheme.shapes.medium)
            .border(1.dp, colors.hairline, FrameflowTheme.shapes.medium)
            .padding(12.dp),
        // Characters, not letters: never more than the title keeps, which counts letters.
        inputTransformation = InputTransformation.maxLengthReject(TextClip.MAX_TEXT),
        lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 2, maxHeightInLines = 4),
        textStyle = FrameflowTheme.typography.body.copy(color = colors.textPrimary),
        cursorBrush = SolidColor(colors.textPrimary),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
    )
}

/** Words typed and not yet back from the project, oldest first. */
private class Echoes {
    private val pending = ArrayDeque<String>()
    private var replacing: String? = null

    /** The field now holds [words]; true when they were typed, so the title should get them. */
    fun typed(words: String): Boolean {
        val fromElsewhere = words == replacing
        replacing = null
        if (fromElsewhere) return false
        pending.addLast(words)
        return true
    }

    /** The title's words are [words]: typing coming back, or a change from elsewhere for the field. */
    fun arrived(words: String, field: TextFieldState) {
        val echo = pending.indexOf(words)
        when {
            field.text.toString() == words -> pending.clear()
            echo >= 0 -> repeat(echo + 1) { pending.removeFirst() }
            else -> {
                pending.clear()
                replacing = words
                field.setTextAndPlaceCursorAtEnd(words)
            }
        }
    }
}

/** The phone's fonts and the user's, each named in its own face; Bold, Italic and Import. */
@Composable
private fun FontTab(panel: TextPanelUi, onChange: (TextClip) -> Unit, onImport: () -> Unit, onDelete: (String) -> Unit) {
    val text = panel.text
    val style = text.style
    val families = remember(panel.faces) { panel.faces.mapValues { FontFamily(it.value) } }
    var deleting by remember { mutableStateOf<UserFont?>(null) }
    val deleteLabel = stringResource(R.string.editor_tool_delete)
    ChipRow {
        for (name in TextStyle.SYSTEM_FONTS) {
            val id = "system:$name"
            FfChip(
                text = stringResource(systemFontLabel(name)),
                selected = style.fontId == id,
                onClick = { onChange(text.styled { copy(fontId = id) }) },
                fontFamily = families[id],
            )
        }
        for (font in panel.fonts) {
            val id = TextStyle.font(font.id)
            FfChip(
                text = font.name,
                selected = style.fontId == id,
                onClick = { onChange(text.styled { copy(fontId = id) }) },
                fontFamily = families[id],
                onLongClick = { deleting = font },
                onLongClickLabel = deleteLabel,
            )
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.sm)) {
        FfChip(text = stringResource(R.string.editor_text_bold), selected = style.bold, onClick = { onChange(text.styled { copy(bold = !bold) }) })
        FfChip(text = stringResource(R.string.editor_text_italic), selected = style.italic, onClick = { onChange(text.styled { copy(italic = !italic) }) })
        Spacer(Modifier.weight(1f))
        FfButton(
            text = stringResource(R.string.editor_text_import_font),
            onClick = onImport,
            style = FfButtonStyle.Ghost,
            icon = FfIcons.Font,
            compact = true,
        )
    }
    if (panel.missingFont) Note(stringResource(R.string.editor_text_font_missing))
    deleting?.let { font ->
        FfConfirmDialog(
            title = stringResource(R.string.editor_text_delete_font, font.name),
            message = stringResource(R.string.editor_text_delete_font_message),
            confirmLabel = deleteLabel,
            dismissLabel = stringResource(R.string.editor_cancel),
            onConfirm = {
                deleting = null
                onDelete(font.id)
            },
            onDismiss = { deleting = null },
            destructive = true,
        )
    }
}

private enum class StyleSection(@StringRes val label: Int) {
    COLOR(R.string.editor_text_section_colour),
    OUTLINE(R.string.editor_text_section_outline),
    SHADOW(R.string.editor_text_section_shadow),
    BACKGROUND(R.string.editor_text_section_background),
    LAYOUT(R.string.editor_text_section_layout),
}

/** Colour, outline, shadow, background and layout, one section at a time. */
@Composable
private fun StyleTab(text: TextClip, onPreview: (TextClip?) -> Unit, onChange: (TextClip) -> Unit) {
    var section by rememberSaveable { mutableStateOf(StyleSection.COLOR) }
    val style = text.style
    ChipRow {
        for (entry in StyleSection.entries) {
            FfChip(text = stringResource(entry.label), selected = section == entry, onClick = { section = entry })
        }
    }
    when (section) {
        StyleSection.COLOR -> {
            ColorSwatches(selectedArgb = style.colorArgb, onPick = { rgb -> onChange(text.styled { copy(colorArgb = recoloured(colorArgb, rgb)) }) })
            TextSlider(
                key = "${text.id}:opacity",
                label = stringResource(R.string.editor_text_opacity),
                committed = text.placement.opacity,
                range = 0f..1f,
                valueText = { percentLabel(it) },
                preview = { onPreview(text.copy(placement = text.placement.copy(opacity = it))) },
                commit = { onChange(text.copy(placement = text.placement.copy(opacity = it))) },
            )
        }
        StyleSection.OUTLINE -> {
            val on = style.outlineWidth > 0f && shows(style.outlineArgb)
            ColorSwatches(
                selectedArgb = style.outlineArgb.takeIf { on },
                onPick = { rgb ->
                    onChange(text.styled { copy(outlineArgb = recoloured(outlineArgb, rgb), outlineWidth = if (on) outlineWidth else OUTLINE_WIDTH) })
                },
                onNone = { onChange(text.styled { copy(outlineWidth = 0f) }) },
            )
            if (on) {
                StyleSlider(text, "outline", R.string.editor_text_outline_width, style.outlineWidth, MIN_OUTLINE..MAX_OUTLINE, onPreview, onChange) {
                    copy(outlineWidth = it)
                }
            }
        }
        StyleSection.SHADOW -> {
            val on = shows(style.shadowArgb) && (style.shadowBlur > 0f || style.shadowDistance > 0f)
            ColorSwatches(
                selectedArgb = style.shadowArgb.takeIf { on },
                onPick = { rgb ->
                    onChange(
                        text.styled {
                            val back = if (shadowBlur > 0f || shadowDistance > 0f) this else copy(shadowBlur = DEFAULT.shadowBlur, shadowDistance = DEFAULT.shadowDistance)
                            back.copy(shadowArgb = recoloured(shadowArgb, rgb, alphaWhenOff = DEFAULT.shadowArgb ushr 24))
                        },
                    )
                },
                onNone = { onChange(text.styled { copy(shadowArgb = shadowArgb and 0xFFFFFF) }) },
            )
            if (on) {
                StyleSlider(text, "blur", R.string.editor_text_shadow_blur, style.shadowBlur, 0f..MAX_SHADOW, onPreview, onChange) { copy(shadowBlur = it) }
                StyleSlider(text, "distance", R.string.editor_text_shadow_distance, style.shadowDistance, 0f..MAX_SHADOW, onPreview, onChange) {
                    copy(shadowDistance = it)
                }
            }
        }
        StyleSection.BACKGROUND -> {
            val on = shows(style.backgroundArgb)
            ColorSwatches(
                selectedArgb = style.backgroundArgb.takeIf { on },
                onPick = { rgb -> onChange(text.styled { copy(backgroundArgb = recoloured(backgroundArgb, rgb)) }) },
                onNone = { onChange(text.styled { copy(backgroundArgb = 0) }) },
            )
            if (on) {
                StyleSlider(text, "fill", R.string.editor_text_opacity, (style.backgroundArgb ushr 24) / 255f, MIN_BACKGROUND_ALPHA..1f, onPreview, onChange) {
                    copy(backgroundArgb = ((it * 255).roundToInt().coerceIn(1, 255) shl 24) or (backgroundArgb and 0xFFFFFF))
                }
                StyleSlider(text, "roundness", R.string.editor_text_roundness, style.backgroundRadius, 0f..1f, onPreview, onChange) {
                    copy(backgroundRadius = it)
                }
            }
        }
        StyleSection.LAYOUT -> {
            Row(horizontalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.sm)) {
                for (align in TextAlignment.entries) {
                    AlignButton(align, selected = style.align == align, onClick = { onChange(text.styled { copy(align = align) }) })
                }
            }
            StyleSlider(text, "letters", R.string.editor_text_letter_spacing, style.letterSpacing, MIN_LETTERS..MAX_LETTERS, onPreview, onChange) {
                copy(letterSpacing = it)
            }
            StyleSlider(text, "lines", R.string.editor_text_line_spacing, style.lineSpacing, MIN_LINES..MAX_LINES, onPreview, onChange) {
                copy(lineSpacing = it)
            }
        }
    }
}

/** A slider for one number of [text]'s style, shown as a percentage. */
@Composable
private fun StyleSlider(
    text: TextClip,
    name: String,
    @StringRes label: Int,
    committed: Float,
    range: ClosedFloatingPointRange<Float>,
    onPreview: (TextClip?) -> Unit,
    onChange: (TextClip) -> Unit,
    set: TextStyle.(Float) -> TextStyle,
) {
    TextSlider(
        key = "${text.id}:$name",
        label = stringResource(label),
        committed = committed,
        range = range,
        valueText = { percentLabel(it) },
        preview = { onPreview(text.styled { set(it) }) },
        commit = { onChange(text.styled { set(it) }) },
    )
}

/** A labelled slider that tries its value as it moves and sets it on release. */
@Composable
private fun TextSlider(
    key: String,
    label: String,
    committed: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: @Composable (Float) -> String,
    preview: ((Float) -> Unit)?,
    commit: (Float) -> Unit,
) {
    var pending by rememberPending(key, committed)
    val value = (pending ?: committed).coerceIn(range)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            modifier = Modifier.width(LABEL_WIDTH),
            style = FrameflowTheme.typography.caption,
            color = FrameflowTheme.colors.textSecondary,
            maxLines = 2,
        )
        SliderRow(
            value = value,
            valueRange = range,
            onValueChange = {
                pending = it
                preview?.invoke(it)
            },
            onValueChangeFinished = { pending?.let(commit) },
            label = label,
            valueText = valueText(value),
        )
    }
}

@Composable
private fun AlignButton(align: TextAlignment, selected: Boolean, onClick: () -> Unit) {
    val colors = FrameflowTheme.colors
    val shape = FrameflowTheme.shapes.small
    val (icon, label) = when (align) {
        TextAlignment.START -> FfIcons.AlignLeft to R.string.editor_text_align_start
        TextAlignment.CENTER -> FfIcons.AlignCenter to R.string.editor_text_align_center
        TextAlignment.END -> FfIcons.AlignRight to R.string.editor_text_align_end
    }
    val description = stringResource(label)
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(shape)
            .background(if (selected) colors.surface3 else Color.Transparent)
            .border(1.dp, if (selected) colors.surface3 else colors.hairline, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        FfIconImage(icon, contentDescription = null, modifier = Modifier.size(22.dp), tint = if (selected) colors.textPrimary else colors.textSecondary)
    }
}

private enum class MotionSection(@StringRes val label: Int) {
    IN(R.string.editor_text_way_in),
    OUT(R.string.editor_text_way_out),
    LOOP(R.string.editor_text_loop),
}

/**
 * How the title comes in, goes out and moves while it shows, one at a time as the style's
 * sections are, so the tab fits without scrolling; each length is set on release.
 */
@Composable
private fun AnimationTab(text: TextClip, onChange: (TextClip) -> Unit) {
    var section by rememberSaveable { mutableStateOf(MotionSection.IN) }
    val animation = text.animation
    fun animated(change: TextAnimation.() -> TextAnimation) = onChange(text.copy(animation = animation.change()))
    ChipRow {
        for (entry in MotionSection.entries) {
            FfChip(text = stringResource(entry.label), selected = section == entry, onClick = { section = entry })
        }
    }
    when (section) {
        MotionSection.IN -> {
            ChipRow {
                for (enter in TextEnter.entries) {
                    FfChip(
                        text = stringResource(enterLabel(enter)),
                        selected = animation.enter == enter,
                        onClick = { animated { copy(enter = enter) } },
                        modifier = Modifier.testTag("enter_${enter.name}"),
                    )
                }
            }
            if (animation.enter != TextEnter.NONE) {
                LengthSlider("${text.id}:in", R.string.editor_text_way_in_length, animation.enterUs) { animated { copy(enterUs = it) } }
            }
        }
        MotionSection.OUT -> {
            ChipRow {
                for (exit in TextExit.entries) {
                    FfChip(
                        text = stringResource(exitLabel(exit)),
                        selected = animation.exit == exit,
                        onClick = { animated { copy(exit = exit) } },
                        modifier = Modifier.testTag("exit_${exit.name}"),
                    )
                }
            }
            if (animation.exit != TextExit.NONE) {
                LengthSlider("${text.id}:out", R.string.editor_text_way_out_length, animation.exitUs) { animated { copy(exitUs = it) } }
            }
        }
        MotionSection.LOOP -> ChipRow {
            for (loop in TextLoop.entries) {
                FfChip(
                    text = stringResource(loopLabel(loop)),
                    selected = animation.loop == loop,
                    onClick = { animated { copy(loop = loop) } },
                    modifier = Modifier.testTag("loop_${loop.name}"),
                )
            }
        }
    }
}

/** A length of 0.1 to 2 seconds in tenths. */
@Composable
private fun LengthSlider(key: String, @StringRes label: Int, committedUs: Long, onLength: (Long) -> Unit) {
    TextSlider(
        key = key,
        label = stringResource(label),
        committed = committedUs / 1_000_000f,
        range = TextAnimation.MIN_US / 1_000_000f..TextAnimation.MAX_US / 1_000_000f,
        valueText = { lengthLabel((it * 1_000_000).roundToLong()) },
        preview = null,
        commit = { seconds -> onLength((seconds * 10).roundToLong().coerceIn(1, 20) * 100_000) },
    )
}

@Composable
private fun Note(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.sm)) {
        FfIconImage(FfIcons.Warning, contentDescription = null, modifier = Modifier.size(20.dp), tint = FrameflowTheme.colors.textSecondary)
        Text(text = text, style = FrameflowTheme.typography.bodySmall, color = FrameflowTheme.colors.textSecondary)
    }
}

private fun TextClip.styled(change: TextStyle.() -> TextStyle): TextClip = copy(style = style.change())

private fun shows(argb: Int): Boolean = argb ushr 24 != 0

@StringRes
private fun systemFontLabel(name: String): Int = when (name) {
    "medium" -> R.string.editor_font_medium
    "black" -> R.string.editor_font_black
    "condensed" -> R.string.editor_font_condensed
    "light" -> R.string.editor_font_light
    "serif" -> R.string.editor_font_serif
    "mono" -> R.string.editor_font_mono
    "casual" -> R.string.editor_font_casual
    "script" -> R.string.editor_font_script
    else -> R.string.editor_font_sans
}

@StringRes
private fun enterLabel(enter: TextEnter): Int = when (enter) {
    TextEnter.NONE -> R.string.editor_text_none
    TextEnter.FADE -> R.string.editor_motion_fade
    TextEnter.SLIDE_UP -> R.string.editor_motion_slide_up
    TextEnter.SLIDE_DOWN -> R.string.editor_motion_slide_down
    TextEnter.SLIDE_LEFT -> R.string.editor_motion_slide_left
    TextEnter.SLIDE_RIGHT -> R.string.editor_motion_slide_right
    TextEnter.POP -> R.string.editor_motion_pop
    TextEnter.ZOOM -> R.string.editor_motion_zoom
    TextEnter.TYPEWRITER -> R.string.editor_motion_typewriter
}

@StringRes
private fun exitLabel(exit: TextExit): Int = when (exit) {
    TextExit.NONE -> R.string.editor_text_none
    TextExit.FADE -> R.string.editor_motion_fade
    TextExit.SLIDE_UP -> R.string.editor_motion_slide_up
    TextExit.SLIDE_DOWN -> R.string.editor_motion_slide_down
    TextExit.SLIDE_LEFT -> R.string.editor_motion_slide_left
    TextExit.SLIDE_RIGHT -> R.string.editor_motion_slide_right
    TextExit.POP -> R.string.editor_motion_pop
    TextExit.ZOOM -> R.string.editor_motion_zoom
}

@StringRes
private fun loopLabel(loop: TextLoop): Int = when (loop) {
    TextLoop.NONE -> R.string.editor_text_none
    TextLoop.PULSE -> R.string.editor_motion_pulse
    TextLoop.WIGGLE -> R.string.editor_motion_wiggle
    TextLoop.FLOAT -> R.string.editor_motion_float
    TextLoop.BLINK -> R.string.editor_motion_blink
}

/** The tab content scrolls rather than push the preview off the screen. */
private val TAB_MAX_HEIGHT = 196.dp
private val LABEL_WIDTH = 96.dp
private val DEFAULT = TextStyle()

/** A new outline's width, as captions have. */
private const val OUTLINE_WIDTH = 0.12f
private const val MIN_OUTLINE = 0.02f
private const val MAX_OUTLINE = 0.3f
private const val MAX_SHADOW = 0.5f
private const val MIN_BACKGROUND_ALPHA = 0.1f
private const val MIN_LETTERS = -0.1f
private const val MAX_LETTERS = 0.5f
private const val MIN_LINES = -0.3f
private const val MAX_LINES = 1f
