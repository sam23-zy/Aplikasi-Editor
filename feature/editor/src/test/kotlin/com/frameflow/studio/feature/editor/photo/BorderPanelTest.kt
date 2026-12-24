package com.frameflow.studio.feature.editor.photo

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.PhotoBorder
import kotlin.math.roundToInt
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class BorderPanelTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<PhotoBorder?>()
    private val previews = mutableListOf<PhotoBorder?>()
    private var done = 0
    private var border by mutableStateOf<PhotoBorder?>(null)

    private fun show(start: PhotoBorder?) {
        border = start
        compose.setContent {
            FrameflowTheme {
                BorderPanel(
                    border = border,
                    onBorder = {
                        calls += it
                        border = it
                    },
                    onDone = { done++ },
                    onPreview = { previews += it },
                )
            }
        }
    }

    @Test
    fun switchOnAddsTheDefaultBorder() {
        show(null)
        compose.onAllNodesWithText("Width").assertCountEquals(0)

        compose.onNode(isToggleable()).assertIsOff().performClick()

        assertEquals(listOf<PhotoBorder?>(PhotoBorder()), calls, "white, 5% of the shorter side")
        compose.onNode(isToggleable()).assertIsOn()
        compose.onNodeWithText("Width").assertExists()
        compose.onNodeWithText("5%").assertExists()
    }

    @Test
    fun widthCommitsOnRelease() {
        show(PhotoBorder())

        compose.onNodeWithContentDescription("Width").performTouchInput { swipeRight(startX = left + width * 0.25f, endX = right) }

        assertTrue(previews.any { it != null && it.width > 0.05f }, "the drag shows on the photo: $previews")
        assertEquals(1, calls.size, "one step on release: $calls")
        val dragged = calls.single()!!.width
        assertTrue(dragged in 0.15f..PhotoBorder.MAX_WIDTH, "it follows the finger towards the end: $dragged")
        assertEquals((dragged * 100).roundToInt() / 100f, dragged, "in whole percent")

        compose.onNodeWithContentDescription("Width").performSemanticsAction(SemanticsActions.SetProgress) { it(1f) }
        assertEquals(PhotoBorder(width = PhotoBorder.MAX_WIDTH), calls.last(), "the most is 20% of the shorter side")
        compose.onNodeWithText("20%").assertExists()

        compose.onNodeWithContentDescription("Width").performSemanticsAction(SemanticsActions.SetProgress) { it(0.1f) }
        assertEquals(PhotoBorder(width = 0.1f), calls.last())
        compose.onNodeWithText("10%").assertExists()
    }

    @Test
    fun swatchSetsTheColour() {
        show(PhotoBorder(width = 0.08f))

        compose.onNodeWithContentDescription("Black").performClick()

        assertEquals(listOf<PhotoBorder?>(PhotoBorder(width = 0.08f, colorArgb = 0xFF000000.toInt())), calls, "an opaque colour, the width kept")
    }

    @Test
    fun switchOffRemovesIt() {
        show(PhotoBorder(width = 0.12f, colorArgb = 0xFF000000.toInt()))

        compose.onNode(isToggleable()).assertIsOn().performClick()

        assertEquals(listOf<PhotoBorder?>(null), calls)
        compose.onAllNodesWithText("Width").assertCountEquals(0)
        compose.onAllNodesWithContentDescription("Black").assertCountEquals(0)
        compose.onNodeWithContentDescription("Done").performClick()
        assertEquals(1, done)
    }
}
