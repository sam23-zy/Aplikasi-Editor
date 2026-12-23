package com.frameflow.studio.feature.editor.transitions

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.Transition
import com.frameflow.studio.core.model.TransitionKind
import com.frameflow.studio.feature.editor.RecordingActions
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class TransitionsPanelTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()
    private var panel by mutableStateOf(TransitionPanelUi("c2", current = null, limitUs = 1_500_000, canApplyToAll = false))

    private fun show() {
        compose.setContent {
            FrameflowTheme {
                TransitionsPanel(panel = panel, actions = RecordingActions(calls))
            }
        }
    }

    private val tiles = listOf("NONE") + TransitionKind.entries.map { it.name }

    private val isTile = SemanticsMatcher("a transition tile") {
        it.config.getOrNull(SemanticsProperties.TestTag)?.removePrefix("transition_") in tiles
    }

    @Test
    fun showsNoneAndTwentyOneKinds() {
        show()

        assertEquals(22, compose.onAllNodes(isTile).fetchSemanticsNodes().size)
        for (tag in tiles) {
            compose.onNodeWithTag("transitions_grid").performScrollToNode(hasTestTag("transition_$tag"))
            compose.onNodeWithTag("transition_$tag").assertIsDisplayed()
        }
        compose.onNodeWithTag("transition_NONE").assertTextContains("None").assertIsSelected()
        compose.onNodeWithTag("transition_DIP_BLACK").assertTextContains("Dip to black").assertIsNotSelected()
        compose.onNodeWithTag("transition_GLITCH").assertTextContains("Glitch")
    }

    @Test
    fun tappingAKindCallsSet() {
        show()

        // A first transition gets the default length, and plays.
        compose.onNodeWithTag("transition_DISSOLVE").performClick()
        assertEquals(listOf("transition:c2:DISSOLVE:500000", "previewTransition:c2"), calls)

        // Another kind keeps the length chosen.
        calls.clear()
        panel = panel.copy(current = Transition(TransitionKind.DISSOLVE, 1_200_000))
        compose.onNodeWithTag("transition_DISSOLVE").assertIsSelected()
        compose.onNodeWithTag("transition_SPIN").performScrollTo().performClick()
        assertEquals(listOf("transition:c2:SPIN:1200000", "previewTransition:c2"), calls)

        // None takes it away: there is nothing to play.
        calls.clear()
        compose.onNodeWithTag("transition_NONE").performScrollTo().performClick()
        assertEquals(listOf("transition:c2:null"), calls)
    }

    @Test
    fun sliderShowsTheLimit() {
        show()
        // With no transition there is no length to set.
        compose.onNodeWithContentDescription("Duration").assertIsNotEnabled()
        panel = panel.copy(current = Transition(TransitionKind.DISSOLVE, 500_000))

        compose.onNodeWithText("Up to 1.5 s").assertIsDisplayed()
        compose.onNodeWithContentDescription("Duration")
            .assertIsEnabled()
            .performSemanticsAction(SemanticsActions.SetProgress) { it(1.5f) }

        assertEquals(listOf("transition:c2:DISSOLVE:1500000", "previewTransition:c2"), calls)
    }

    @Test
    fun applyToAllSendsTheChoice() {
        show()
        compose.onNodeWithTag("transitions_apply_all").assertIsNotEnabled()

        panel = panel.copy(current = Transition(TransitionKind.WIPE_UP, 800_000), canApplyToAll = true)
        compose.onNodeWithTag("transitions_apply_all").assertIsEnabled().performClick()

        assertEquals(listOf("transitionAll:WIPE_UP:800000"), calls)
    }
}
