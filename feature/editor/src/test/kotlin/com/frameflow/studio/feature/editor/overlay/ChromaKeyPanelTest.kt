package com.frameflow.studio.feature.editor.overlay

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ChromaKey
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class ChromaKeyPanelTest {
    @get:Rule
    val compose = createComposeRule()

    private val keys = mutableListOf<ChromaKey?>()
    private val picks = mutableListOf<Boolean>()

    private fun show(key: ChromaKey?, picking: Boolean = false) {
        compose.setContent {
            FrameflowTheme {
                ChromaKeyPanel(key = key, picking = picking, onKey = { keys += it }, onPick = { picks += it }, onDone = {})
            }
        }
    }

    @Test
    fun switchOnSetsTheDefaultKey() {
        show(key = null)
        compose.onNodeWithContentDescription("Strength").assertDoesNotExist()

        compose.onNodeWithText("Remove a colour").assertIsOff().performClick()

        assertEquals(listOf<ChromaKey?>(ChromaKey()), keys)
    }

    @Test
    fun switchOffRemovesIt() {
        show(key = ChromaKey(strength = 0.7f))

        compose.onNodeWithText("Remove a colour").assertIsOn().performClick()

        assertEquals(listOf<ChromaKey?>(null), keys)
    }

    @Test
    fun slidersCommitOnRelease() {
        show(key = ChromaKey())

        compose.onNodeWithContentDescription("Strength").performScrollTo().performTouchInput { swipeRight(startX = centerX, endX = right) }

        val committed = keys.single()
        assertTrue(committed!!.strength > 0.4f, "dragged up from 40%: $committed")
        assertEquals(ChromaKey().copy(strength = committed.strength), committed, "only Strength changes")
    }

    @Test
    fun eachSliderSetsItsOwnValue() {
        show(key = ChromaKey())

        compose.onNodeWithContentDescription("Softness").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(90f) }
        compose.onNodeWithContentDescription("Spill").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(10f) }

        assertEquals(listOf<ChromaKey?>(ChromaKey(softness = 0.9f), ChromaKey(spill = 0.1f)), keys)
    }

    @Test
    fun eyedropperStartsPicking() {
        show(key = ChromaKey())
        compose.onNodeWithText("Tap the overlay to pick its colour").assertDoesNotExist()

        compose.onNodeWithText("Pick colour").performClick()

        assertEquals(listOf(true), picks)
    }

    @Test
    fun whilePickingTheHintShowsAndATapStops() {
        show(key = ChromaKey(), picking = true)

        compose.onNodeWithText("Tap the overlay to pick its colour").assertExists()
        compose.onNodeWithText("Pick colour").performClick()

        assertEquals(listOf(false), picks)
    }
}
