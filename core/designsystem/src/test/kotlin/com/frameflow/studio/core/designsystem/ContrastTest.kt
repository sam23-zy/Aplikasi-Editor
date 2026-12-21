package com.frameflow.studio.core.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.frameflow.studio.core.designsystem.component.FfTagStyle
import com.frameflow.studio.core.designsystem.component.chipColors
import com.frameflow.studio.core.designsystem.component.tagColors
import com.frameflow.studio.core.designsystem.theme.DarkFfColors
import com.frameflow.studio.core.designsystem.theme.FfColors
import com.frameflow.studio.core.designsystem.theme.LightFfColors
import kotlin.test.assertTrue
import org.junit.Test

/** Small text must reach WCAG AA (4.5:1) against what it sits on, in both themes. */
class ContrastTest {
    private val palettes = mapOf("dark" to DarkFfColors, "light" to LightFfColors)

    private fun contrast(foreground: Color, background: Color): Double {
        val (high, low) = listOf(foreground.luminance(), background.luminance()).sortedDescending()
        return (high + 0.05) / (low + 0.05)
    }

    private fun assertReadable(what: String, foreground: Color, background: Color, canvas: Color) {
        val ratio = contrast(foreground.compositeOver(canvas), background.compositeOver(canvas))
        assertTrue(ratio >= AA_SMALL_TEXT, "$what: %.2f:1 is below 4.5:1".format(ratio))
    }

    @Test
    fun everyTagIsReadable() {
        for ((theme, colors) in palettes) {
            for (style in FfTagStyle.entries) {
                val tag = colors.tagColors(style)
                assertReadable("$theme $style tag", tag.foreground, tag.background, colors.canvas)
            }
        }
    }

    @Test
    fun chipLabelsAndCountsAreReadable() {
        for ((theme, colors) in palettes) {
            for (selected in listOf(false, true)) {
                val chip = colors.chipColors(selected)
                val state = if (selected) "selected" else "unselected"
                assertReadable("$theme $state chip label", chip.label, chip.background, colors.canvas)
                assertReadable("$theme $state chip count", chip.count, chip.background, colors.canvas)
            }
        }
    }

    @Test
    fun numbersOnTheAccentAreReadable() {
        for ((theme, colors: FfColors) in palettes) {
            assertReadable("$theme text on accent", colors.onAccent, colors.accent, colors.canvas)
        }
    }

    private companion object {
        const val AA_SMALL_TEXT = 4.5
    }
}
