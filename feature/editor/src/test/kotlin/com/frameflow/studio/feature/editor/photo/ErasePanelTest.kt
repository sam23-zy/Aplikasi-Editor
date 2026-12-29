package com.frameflow.studio.feature.editor.photo

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.cloud.photo.BrushPoint
import com.frameflow.studio.core.ai.cloud.photo.BrushStroke
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ai.KeyState
import com.frameflow.studio.feature.editor.EraseUi
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class ErasePanelTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()
    private val stroke = BrushStroke(listOf(BrushPoint(0.5f, 0.5f)), radius = 0.04f, erase = false)
    private var shown by mutableStateOf(EraseUi(400, 300, key = KeyState.SAVED))

    private fun show() {
        compose.setContent {
            FrameflowTheme {
                ErasePanel(
                    erase = shown,
                    onEraser = { calls += "eraser:$it" },
                    onSize = { calls += "size:$it" },
                    onClear = { calls += "clear" },
                    onRemove = { calls += "remove" },
                    onAddKey = { calls += "addKey" },
                    onDone = { calls += "done" },
                )
            }
        }
    }

    @Test
    fun withoutAKeyRemoveIsNotOfferedAndTheLineSaysWhere() {
        shown = EraseUi(400, 300, strokes = listOf(stroke), brushed = true, key = KeyState.NOT_SET)
        show()

        compose.onNodeWithText("Remove").assertDoesNotExist()
        compose.onNodeWithText("Add your Stability AI key in Settings › AI providers.").assertExists()
        compose.onNodeWithText("Uses Stability AI").assertExists()
        compose.onNodeWithText("Add key").performClick()
        assertEquals(listOf("addKey"), calls)

        shown = shown.copy(key = KeyState.ENTER_AGAIN)
        compose.onNodeWithText("Enter your Stability AI key again in Settings › AI providers.").assertExists()
        compose.onNodeWithText("Remove").assertDoesNotExist()
    }

    @Test
    fun removeShowsOnceSomethingIsBrushed() {
        show()
        compose.onNodeWithText("Brush over what to remove.").assertExists()
        compose.onNodeWithText("Remove").assertDoesNotExist()
        compose.onNodeWithText("Clear").assertIsNotEnabled()

        shown = shown.copy(strokes = listOf(stroke), brushed = true)
        compose.onNodeWithText("Clear").assertIsEnabled()
        compose.onNodeWithText("Remove").performClick()
        compose.onNodeWithText("Clear").performClick()

        shown = shown.copy(strokes = listOf(stroke, stroke.copy(erase = true)), brushed = false)
        compose.onNodeWithText("Remove").assertDoesNotExist()
        assertEquals(listOf("remove", "clear"), calls)
    }

    @Test
    fun theBrushOrTheEraser() {
        show()
        compose.onNodeWithText("Brush").assertIsSelected()

        compose.onNodeWithText("Eraser").performClick()
        shown = shown.copy(eraser = true)
        compose.onNodeWithText("Eraser").assertIsSelected()
        compose.onNodeWithText("Brush").performClick()
        compose.onNodeWithText("Size").assertExists()
        compose.onNodeWithText("4").assertExists()

        assertEquals(listOf("eraser:true", "eraser:false"), calls)
    }

    @Test
    fun aPhotoErasedHereCanBeReported() {
        shown = EraseUi(400, 300, key = KeyState.SAVED, isResult = true)
        show()

        compose.onNodeWithText("Report").performClick()

        compose.onNodeWithText("Report this result").assertExists()
        compose.onNodeWithText("Include my prompt").assertDoesNotExist()
    }

    @Test
    fun aPhotoNotErasedHereHasNothingToReport() {
        show()

        compose.onNodeWithText("Report").assertDoesNotExist()
    }
}
