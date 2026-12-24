package com.frameflow.studio.feature.editor.text

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.data.fonts.UserFont
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.TextClip
import com.frameflow.studio.core.model.TextEnter
import com.frameflow.studio.core.model.TextExit
import com.frameflow.studio.core.model.TextLoop
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class TextPanelTest {
    @get:Rule
    val compose = createComposeRule()

    private var panel by mutableStateOf(TextPanelUi(TextTab.EDIT, TextClip("t1", 0, 3_000_000, "Hello"), fonts = emptyList(), missingFont = false))
    private val typed = mutableListOf<String>()
    private val changes = mutableListOf<TextClip>()
    private val calls = mutableListOf<String>()

    private fun show(tab: TextTab, fonts: List<UserFont> = emptyList(), missingFont: Boolean = false) {
        panel = panel.copy(tab = tab, fonts = fonts, missingFont = missingFont)
        compose.setContent {
            FrameflowTheme {
                TextPanel(
                    panel = panel,
                    onTab = {
                        calls += "tab:$it"
                        panel = panel.copy(tab = it)
                    },
                    onType = { typed += it },
                    onPreview = {},
                    onChange = {
                        changes += it
                        // As the editor does: the change comes back as the text being edited.
                        panel = panel.copy(text = it)
                    },
                    onImportFont = { calls += "importFont" },
                    onDeleteFont = { calls += "deleteFont:$it" },
                    onDone = { calls += "done" },
                )
            }
        }
    }

    @Test
    fun typingCallsTypeText() {
        show(TextTab.EDIT)

        compose.onNodeWithTag("text_words").performTextReplacement("Hello there")
        // The field hands its words on as the frame after the change is drawn.
        compose.waitForIdle()

        assertEquals("Hello there", typed.last())
        assertEquals(emptyList(), changes, "words are typed, not changed as a style")
    }

    @Test
    fun tabsSwitch() {
        show(TextTab.EDIT)

        compose.onNodeWithText("Style").performClick()

        assertEquals(listOf("tab:STYLE"), calls)
    }

    @Test
    fun boldToggles() {
        show(TextTab.FONT)

        compose.onNodeWithText("Bold").performScrollTo().performClick()
        compose.onNodeWithText("Italic").performScrollTo().performClick()

        assertEquals(listOf(false, false), changes.map { it.style.bold })
        assertEquals(listOf(false, true), changes.map { it.style.italic })
    }

    @Test
    fun builtinFontsComeFirstInThePicker() {
        show(TextTab.FONT)

        // Unclipped positions: the row scrolls, and Sans starts out of view.
        val bebas = compose.onNodeWithText("Bebas Neue").fetchSemanticsNode().positionInRoot
        val sans = compose.onNodeWithText("Sans").fetchSemanticsNode().positionInRoot
        assertTrue(bebas.x < sans.x, "the bundled fonts come before the phone's")
        compose.onNodeWithText("Monoton").performScrollTo().assertIsDisplayed()

        compose.onNodeWithText("Bebas Neue").performScrollTo().performClick()
        assertEquals("builtin:bebas", changes.single().style.fontId)
    }

    @Test
    fun aSystemFontIsPicked() {
        show(TextTab.FONT)

        compose.onNodeWithText("Serif").performScrollTo().performClick()

        assertEquals("system:serif", changes.single().style.fontId)
    }

    @Test
    fun importFontButtonLaunches() {
        show(TextTab.FONT)

        compose.onNodeWithText("Import font").performScrollTo().performClick()

        assertEquals(listOf("importFont"), calls)
    }

    @Test
    fun anImportedFontIsPickedOrDeleted() {
        show(TextTab.FONT, fonts = listOf(UserFont("f1", "Brush", 5)))

        compose.onNodeWithText("Brush").performScrollTo().performClick()
        assertEquals("font:f1", changes.single().style.fontId)

        compose.onNodeWithText("Brush").performTouchInput { longClick() }
        compose.onNodeWithText("Delete").performClick()
        assertEquals(listOf("deleteFont:f1"), calls)
    }

    @Test
    fun aMissingFontIsNamed() {
        show(TextTab.FONT, missingFont = true)

        compose.onNodeWithText("This font isn't on this phone; showing Sans.").assertIsDisplayed()
    }

    @Test
    fun swatchSetsTheColour() {
        show(TextTab.STYLE)

        compose.onNodeWithContentDescription("Red").performScrollTo().performClick()

        assertEquals(0xFFE53935.toInt(), changes.single().style.colorArgb)
    }

    @Test
    fun aSwatchKeepsTheColoursOpacity() {
        panel = panel.copy(text = panel.text.copy(style = panel.text.style.copy(colorArgb = 0x80FFFFFF.toInt())))
        show(TextTab.STYLE)

        compose.onNodeWithContentDescription("Blue").performScrollTo().performClick()

        assertEquals(0x801E88E5.toInt(), changes.single().style.colorArgb)
    }

    @Test
    fun theBackgroundCanBeTurnedOnAndOff() {
        show(TextTab.STYLE)

        compose.onNodeWithText("Background").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Black").performScrollTo().performClick()
        assertEquals(0xFF000000.toInt(), changes.last().style.backgroundArgb)

        compose.onNodeWithText("None").performScrollTo().performClick()
        assertEquals(0, changes.last().style.backgroundArgb)
    }

    @Test
    fun animationChipsSetInOutAndLoop() {
        show(TextTab.ANIMATION)

        compose.onNodeWithTag("enter_FADE").performScrollTo().performClick()
        compose.onNodeWithText("Out").performClick()
        compose.onNodeWithTag("exit_ZOOM").performScrollTo().performClick()
        compose.onNodeWithText("Loop").performClick()
        compose.onNodeWithTag("loop_PULSE").performScrollTo().performClick()

        val animation = changes.last().animation
        assertEquals(TextEnter.FADE, animation.enter)
        assertEquals(TextExit.ZOOM, animation.exit)
        assertEquals(TextLoop.PULSE, animation.loop)
        assertEquals(3, changes.size)
    }

    @Test
    fun doneCloses() {
        show(TextTab.ANIMATION)

        compose.onNodeWithContentDescription("Done").performClick()

        assertEquals(listOf("done"), calls)
        assertFalse(changes.isNotEmpty())
    }
}
