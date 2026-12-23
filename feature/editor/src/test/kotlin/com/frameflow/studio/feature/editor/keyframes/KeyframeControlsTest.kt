package com.frameflow.studio.feature.editor.keyframes

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.Easing
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class KeyframeControlsTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()
    private var state by mutableStateOf(ui())

    private fun ui(atPlayhead: Easing? = null, canToggle: Boolean = true) =
        KeyframesUi(itemId = "c1", timesUs = listOf(1_000_000), atPlayhead = atPlayhead, canToggle = canToggle)

    private fun show(initial: KeyframesUi) {
        state = initial
        compose.setContent {
            FrameflowTheme {
                KeyframeControls(state = state, onToggle = { calls += "toggle" }, onEasing = { calls += "easing:$it" })
            }
        }
    }

    @Test
    fun diamondIsOutlinedOffAKeyframeAndFilledOnOne() {
        show(ui())
        // The outlined diamond adds; the filled one, on a keyframe, removes.
        compose.onNodeWithContentDescription("Add keyframe").assertExists()
        compose.onNodeWithContentDescription("Remove keyframe").assertDoesNotExist()

        state = ui(atPlayhead = Easing.SMOOTH)

        compose.onNodeWithContentDescription("Remove keyframe").assertExists()
        compose.onNodeWithContentDescription("Add keyframe").assertDoesNotExist()
    }

    @Test
    fun tapToggles() {
        show(ui())

        compose.onNodeWithContentDescription("Add keyframe").performClick()

        assertEquals(listOf("toggle"), calls)
    }

    @Test
    fun easingChipShowsOnlyOnAKeyframe() {
        show(ui())
        compose.onNodeWithText("Smooth").assertDoesNotExist()
        compose.onNodeWithText("Linear").assertDoesNotExist()

        state = ui(atPlayhead = Easing.SMOOTH)

        compose.onNodeWithText("Smooth").assertExists()
    }

    @Test
    fun easingChipSwitchesSmoothAndLinear() {
        show(ui(atPlayhead = Easing.SMOOTH))
        compose.onNodeWithText("Smooth").performClick()

        state = ui(atPlayhead = Easing.LINEAR)
        compose.onNodeWithText("Linear").performClick()

        assertEquals(listOf("easing:LINEAR", "easing:SMOOTH"), calls)
    }

    @Test
    fun diamondIsLabelledForTalkBack() {
        show(ui())
        compose.onNodeWithContentDescription("Add keyframe").assertHasClickAction().assertIsEnabled()

        // At the limit only a keyframe at the playhead can be taken away.
        state = ui(canToggle = false)

        compose.onNodeWithContentDescription("Add keyframe").assertIsNotEnabled()
    }
}
