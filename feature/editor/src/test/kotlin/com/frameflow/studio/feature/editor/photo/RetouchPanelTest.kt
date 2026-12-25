package com.frameflow.studio.feature.editor.photo

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.PhotoRetouch
import com.frameflow.studio.core.testing.testFace
import com.frameflow.studio.feature.editor.RetouchUi
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class RetouchPanelTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()
    private var shown by mutableStateOf(RetouchUi(PhotoRetouch(listOf(testFace()))))

    private fun show() {
        compose.setContent {
            FrameflowTheme {
                RetouchPanel(
                    retouch = shown,
                    onPreview = { smooth, even, eyes, teeth -> calls += "preview:$smooth,$even,$eyes,$teeth" },
                    onCommit = { smooth, even, eyes, teeth -> calls += "commit:$smooth,$even,$eyes,$teeth" },
                    onFindAgain = { calls += "findAgain" },
                    onRemove = { calls += "remove" },
                    onDone = { calls += "done" },
                )
            }
        }
    }

    @Test
    fun fourSlidersAndTheFaceCount() {
        show()
        for (name in listOf("Smooth skin", "Even tone", "Brighten eyes", "Whiten teeth")) compose.onNodeWithText(name).assertExists()
        compose.onNodeWithText("50%").assertExists()
        compose.onAllNodesWithText("30%").assertCountEquals(2)
        compose.onNodeWithText("0%").assertExists()
        compose.onNodeWithText("1 face found").assertExists()

        shown = RetouchUi(PhotoRetouch(listOf(testFace(centerX = 0.3f, size = 0.2f), testFace(centerX = 0.7f, size = 0.2f))))
        compose.onNodeWithText("2 faces found").assertExists()

        compose.onNodeWithContentDescription("Whiten teeth").performTouchInput {
            swipeRight(startX = left + width * 0.05f, endX = right)
        }

        assertTrue(calls.any { it.startsWith("preview:") }, "the teeth are tried as the slider moves: $calls")
        assertEquals(1, calls.count { it.startsWith("commit:") }, "one step on release: $calls")
        val (smooth, even, eyes, teeth) = calls.last().removePrefix("commit:").split(",").map(String::toFloat)
        assertEquals(listOf(0.5f, 0.3f, 0.3f), listOf(smooth, even, eyes), "the other strengths stay")
        assertTrue(teeth > 0.9f, "Whiten teeth slid to the end: $teeth")

        compose.onNodeWithText("Find faces again").performClick()
        compose.onNodeWithText("Remove retouch").performClick()

        assertEquals(listOf("findAgain", "remove"), calls.takeLast(2))
    }
}
