package com.frameflow.studio.feature.editor.captions

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.component.FfChip
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.CaptionPosition
import com.frameflow.studio.core.model.CaptionStyle
import com.frameflow.studio.core.model.TextStyle
import com.frameflow.studio.feature.editor.ChipRow
import com.frameflow.studio.feature.editor.EditorActions
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.ToolPanel
import com.frameflow.studio.feature.editor.percentLabel
import com.frameflow.studio.feature.editor.text.BackgroundPicker
import com.frameflow.studio.feature.editor.text.ColorSwatches
import com.frameflow.studio.feature.editor.text.FontPicker
import com.frameflow.studio.feature.editor.text.OutlinePicker
import com.frameflow.studio.feature.editor.text.StyleSlider
import com.frameflow.studio.feature.editor.text.TextSlider
import com.frameflow.studio.feature.editor.text.recoloured

private enum class CaptionSection(@StringRes val label: Int) {
    FONT(R.string.editor_caption_section_font),
    COLOR(R.string.editor_text_section_colour),
    OUTLINE(R.string.editor_text_section_outline),
    BACKGROUND(R.string.editor_text_section_background),
    POSITION(R.string.editor_caption_section_position),
}

/**
 * How every caption looks, one section at a time: font and size, colour, outline, background, and
 * where they sit with their offset. Each choice is one undo step, a slider's on release, since the
 * preview draws the captions itself. Done goes back to the cues.
 */
@Composable
internal fun CaptionStylePanel(captions: CaptionsUi, actions: EditorActions, onBack: () -> Unit, modifier: Modifier = Modifier) {
    var section by rememberSaveable { mutableStateOf(CaptionSection.FONT) }
    val look = captions.style
    val style = look.style
    val setStyle: (TextStyle) -> Unit = { actions.setCaptionStyle(look.copy(style = it)) }
    ToolPanel(title = stringResource(R.string.editor_caption_style_title), onDone = onBack, modifier = modifier.testTag("caption_style_panel")) {
        ChipRow {
            for (entry in CaptionSection.entries) {
                FfChip(text = stringResource(entry.label), selected = section == entry, onClick = { section = entry })
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = SECTION_MAX_HEIGHT)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(FrameflowTheme.spacing.sm),
        ) {
            when (section) {
                CaptionSection.FONT -> {
                    FontPicker(
                        style = style,
                        fonts = captions.fonts,
                        faces = captions.faces,
                        missingFont = captions.missingFont,
                        onStyle = setStyle,
                        onImport = actions::importFont,
                        onDelete = actions::deleteFont,
                    )
                    StyleSlider(KEY_SIZE, R.string.editor_caption_size, style.size, MIN_SIZE..MAX_SIZE, style, onTry = null, onStyle = setStyle) {
                        copy(size = it)
                    }
                }
                CaptionSection.COLOR -> ColorSwatches(
                    selectedArgb = style.colorArgb,
                    onPick = { rgb -> setStyle(style.copy(colorArgb = recoloured(style.colorArgb, rgb))) },
                )
                CaptionSection.OUTLINE -> OutlinePicker(KEY, style, onTry = null, onStyle = setStyle)
                CaptionSection.BACKGROUND -> BackgroundPicker(KEY, style, onTry = null, onStyle = setStyle)
                CaptionSection.POSITION -> {
                    ChipRow {
                        for (position in CaptionPosition.entries) {
                            FfChip(
                                text = stringResource(positionLabel(position)),
                                selected = look.position == position,
                                // A new position starts at its own offset (the editor sees to it).
                                onClick = { actions.setCaptionStyle(look.copy(position = position)) },
                            )
                        }
                    }
                    TextSlider(
                        key = "$KEY:offset:${look.position}",
                        label = stringResource(R.string.editor_caption_offset),
                        committed = look.offset,
                        range = -CaptionStyle.MAX_OFFSET..CaptionStyle.MAX_OFFSET,
                        valueText = { percentLabel(it) },
                        preview = null,
                        commit = { actions.setCaptionStyle(look.copy(offset = it)) },
                    )
                }
            }
        }
    }
}

@StringRes
private fun positionLabel(position: CaptionPosition): Int = when (position) {
    CaptionPosition.TOP -> R.string.editor_caption_top
    CaptionPosition.MIDDLE -> R.string.editor_caption_middle
    CaptionPosition.BOTTOM -> R.string.editor_caption_bottom
}

/** The section scrolls rather than push the preview off the screen. */
private val SECTION_MAX_HEIGHT = 196.dp

/** Sliders here are the caption track's, whichever cue is selected. */
private const val KEY = "captions"
private const val KEY_SIZE = "captions:size"

/** Captions from 2% to 15% of the frame's shorter side. */
private const val MIN_SIZE = 0.02f
private const val MAX_SIZE = 0.15f
