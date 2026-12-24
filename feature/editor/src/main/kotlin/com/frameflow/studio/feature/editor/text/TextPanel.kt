package com.frameflow.studio.feature.editor.text

import android.graphics.Typeface
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.data.fonts.UserFont
import com.frameflow.studio.core.designsystem.component.FfChip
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
import com.frameflow.studio.feature.editor.ToolPanel
import com.frameflow.studio.feature.editor.lengthLabel
import com.frameflow.studio.feature.editor.percentLabel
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
 * [onPreview] as it moved. Without [showAnimation], as for words on a photo, there is no
 * Animation tab.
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
    showAnimation: Boolean = true,
) {
    val tabs = buildList {
        add(stringResource(R.string.editor_text_tab_edit))
        add(stringResource(R.string.editor_text_tab_font))
        add(stringResource(R.string.editor_text_tab_style))
        if (showAnimation) add(stringResource(R.string.editor_text_tab_animation))
    }
    // The tabs shown are the first of TextTab's, in its order.
    val tab = panel.tab.takeIf { it.ordinal < tabs.size } ?: TextTab.EDIT
    ToolPanel(title = stringResource(R.string.editor_tool_text), onDone = onDone, modifier = modifier) {
        FfTabs(titles = tabs, selected = tab.ordinal, onSelect = { onTab(TextTab.entries[it]) })
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = TAB_MAX_HEIGHT)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.sm),
        ) {
            when (tab) {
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
    FontPicker(
        style = text.style,
        fonts = panel.fonts,
        faces = panel.faces,
        missingFont = panel.missingFont,
        onStyle = { onChange(text.copy(style = it)) },
        onImport = onImport,
        onDelete = onDelete,
    )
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
    val tryStyle: (TextStyle) -> Unit = { onPreview(text.copy(style = it)) }
    val setStyle: (TextStyle) -> Unit = { onChange(text.copy(style = it)) }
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
        StyleSection.OUTLINE -> OutlinePicker(text.id, style, onTry = tryStyle, onStyle = setStyle)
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
                StyleSlider("${text.id}:blur", R.string.editor_text_shadow_blur, style.shadowBlur, 0f..MAX_SHADOW, style, tryStyle, setStyle) { copy(shadowBlur = it) }
                StyleSlider("${text.id}:distance", R.string.editor_text_shadow_distance, style.shadowDistance, 0f..MAX_SHADOW, style, tryStyle, setStyle) {
                    copy(shadowDistance = it)
                }
            }
        }
        StyleSection.BACKGROUND -> BackgroundPicker(text.id, style, onTry = tryStyle, onStyle = setStyle)
        StyleSection.LAYOUT -> {
            Row(horizontalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.sm)) {
                for (align in TextAlignment.entries) {
                    AlignButton(align, selected = style.align == align, onClick = { onChange(text.styled { copy(align = align) }) })
                }
            }
            StyleSlider("${text.id}:letters", R.string.editor_text_letter_spacing, style.letterSpacing, MIN_LETTERS..MAX_LETTERS, style, tryStyle, setStyle) {
                copy(letterSpacing = it)
            }
            StyleSlider("${text.id}:lines", R.string.editor_text_line_spacing, style.lineSpacing, MIN_LINES..MAX_LINES, style, tryStyle, setStyle) {
                copy(lineSpacing = it)
            }
        }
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

private fun TextClip.styled(change: TextStyle.() -> TextStyle): TextClip = copy(style = style.change())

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
private val DEFAULT = TextStyle()
private const val MAX_SHADOW = 0.5f
private const val MIN_LETTERS = -0.1f
private const val MAX_LETTERS = 0.5f
private const val MIN_LINES = -0.3f
private const val MAX_LINES = 1f
