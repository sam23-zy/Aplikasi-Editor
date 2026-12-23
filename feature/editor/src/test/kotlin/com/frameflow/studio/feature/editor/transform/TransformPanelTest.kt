package com.frameflow.studio.feature.editor.transform

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class TransformPanelTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()

    private fun show(zoomPercent: Int, turnDegrees: Int, canReset: Boolean = true) {
        compose.setContent {
            FrameflowTheme {
                TransformPanel(
                    zoomPercent = zoomPercent,
                    turnDegrees = turnDegrees,
                    canReset = canReset,
                    onReset = { calls += "reset" },
                    onDone = { calls += "done" },
                )
            }
        }
    }

    @Test
    fun showsZoomAndTurn() {
        show(zoomPercent = 150, turnDegrees = -15)

        compose.onNodeWithText("Pinch, drag and twist the preview").assertExists()
        compose.onNodeWithText("150%").assertExists()
        compose.onNodeWithText("-15°").assertExists()
    }

    @Test
    fun resetCallsBack() {
        show(zoomPercent = 200, turnDegrees = 0)

        compose.onNodeWithText("Reset").performClick()
        compose.onNodeWithContentDescription("Done").performClick()

        assertEquals(listOf("reset", "done"), calls)
    }

    @Test
    fun resetWaitsForAChange() {
        show(zoomPercent = 100, turnDegrees = 0, canReset = false)

        compose.onNodeWithText("Reset").assertIsNotEnabled()
    }
}
