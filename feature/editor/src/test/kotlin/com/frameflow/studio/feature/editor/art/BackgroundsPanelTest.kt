package com.frameflow.studio.feature.editor.art

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.art.Backdrop
import com.frameflow.studio.feature.editor.EditorStatus
import com.frameflow.studio.feature.editor.EditorTool
import com.frameflow.studio.feature.editor.EditorTools
import com.frameflow.studio.feature.editor.EditorUiState
import com.frameflow.studio.feature.editor.RecordingActions
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class BackgroundsPanelTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val calls = mutableListOf<String>()
    private var state by mutableStateOf(EditorUiState())

    private fun show(canvasArgb: Long = 0xFF000000) {
        state = EditorUiState(status = EditorStatus.READY, projectId = "p1", tool = EditorTool.BACKGROUNDS, canvasArgb = canvasArgb)
        compose.setContent {
            FrameflowTheme { EditorTools(state = state, actions = RecordingActions(calls)) }
        }
    }

    private fun tagged(prefix: String): Int = compose
        .onAllNodes(SemanticsMatcher("tagged $prefix") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(prefix) == true })
        .fetchSemanticsNodes()
        .size

    @Test
    fun thePanelShowsTwentyCardsAndTheCanvasColours() {
        show()

        compose.onNodeWithText("Backgrounds").assertIsDisplayed()
        compose.onNodeWithText("Cards").assertIsDisplayed()
        assertEquals(20, tagged("card_"), "the twelve colours, then the eight gradients")
        compose.onNodeWithText("Canvas colour").assertExists()
        assertEquals(13, tagged("canvas_"), "black, as a project starts, then the twelve colours")
        compose.onNodeWithText("Shows behind clips that do not fill the frame").assertExists()

        compose.onNodeWithTag("card_lilac").performScrollTo().performClick()
        compose.onNodeWithTag("canvas_cobalt").performScrollTo().performClick()
        compose.onNodeWithTag("canvas_black").performScrollTo().performClick()

        assertEquals(listOf("background:lilac", "canvasColor:${0xFF1F4FD1}", "canvasColor:${0xFF000000}"), calls)
    }

    @Test
    fun everyCardAndColourIsReadOutByName() {
        show()

        for (backdrop in Backdrop.entries) {
            val name = compose.activity.getString(backdrop.label)
            val named = compose.onAllNodesWithContentDescription(name).fetchSemanticsNodes().size
            // Each solid colour is a card and a canvas colour; a gradient is a card only.
            assertEquals(if (backdrop.isGradient) 1 else 2, named, name)
        }
        assertEquals(1, compose.onAllNodesWithContentDescription("Black").fetchSemanticsNodes().size)
    }

    @Test
    fun theCurrentCanvasColourIsSelected() {
        show()
        compose.onNodeWithTag("canvas_black").assertIsSelected()
        compose.onNodeWithTag("canvas_coral").assertIsNotSelected()

        state = state.copy(canvasArgb = Backdrop.CORAL.topArgb.toLong() and 0xFFFFFFFF)
        compose.waitForIdle()

        compose.onNodeWithTag("canvas_coral").assertIsSelected()
        compose.onNodeWithTag("canvas_black").assertIsNotSelected()
        assertTrue(calls.isEmpty())
    }
}
