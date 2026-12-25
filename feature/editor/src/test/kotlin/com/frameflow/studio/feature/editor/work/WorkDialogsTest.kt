package com.frameflow.studio.feature.editor.work

import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkDialogsTest {
    @get:Rule
    val compose = createComposeRule()

    private var cancels = 0

    private fun show(work: EditorWork) {
        compose.setContent { FrameflowTheme { WorkDialog(work, onCancel = { cancels++ }) } }
    }

    @Test
    fun reverseDialogShowsThePercentage() {
        show(EditorWork.Reversing(0.4f))

        compose.onNode(isDialog()).assertIsDisplayed()
        compose.onNodeWithText("Reversing… 40%").assertIsDisplayed()
        compose.onNode(
            SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo(0.4f, 0f..1f)),
        ).assertExists()
    }

    @Test
    fun cancelCallsBack() {
        show(EditorWork.Reversing(0f))

        compose.onNodeWithText("Cancel").performClick()

        assertEquals(1, cancels)
    }

    @Test
    fun findingScenesShowsProgressAndCancel() {
        show(EditorWork.FindingScenes(0.4f))

        compose.onNodeWithText("Finding scenes… 40%").assertIsDisplayed()
        compose.onNode(
            SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo(0.4f, 0f..1f)),
        ).assertExists()
        compose.onNodeWithText("Cancel").performClick()

        assertEquals(1, cancels)
    }

    @Test
    fun smartCropNamesTheClipItIsOn() {
        show(EditorWork.SmartCropping(0.375f, part = 2, of = 4))

        compose.onNodeWithText("Following faces… clip 2 of 4").assertIsDisplayed()
        compose.onNode(
            SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo(0.375f, 0f..1f)),
        ).assertExists()
        compose.onNodeWithText("Cancel").performClick()

        assertEquals(1, cancels)
    }

    @Test
    fun smartCropShowsTheFaceModelDownloading() {
        show(EditorWork.SmartCropping(0.4f, part = 1, of = 3, downloading = true))

        compose.onNodeWithText("Downloading the face model… 40%").assertIsDisplayed()
    }

    @Test
    fun listeningNamesThePart() {
        show(EditorWork.Listening(0.375f, part = 2, of = 4, downloading = false))

        compose.onNodeWithText("Listening… 2 of 4").assertIsDisplayed()
        compose.onNode(
            SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo(0.375f, 0f..1f)),
        ).assertExists()
        compose.onNodeWithText("Cancel").performClick()

        assertEquals(1, cancels)
    }

    @Test
    fun listeningShowsTheSpeechModelDownloading() {
        show(EditorWork.Listening(0.4f, part = 1, of = 3, downloading = true))

        compose.onNodeWithText("Downloading the speech model… 40%").assertIsDisplayed()
    }

    @Test
    fun freezingWaitsWithoutCancel() {
        show(EditorWork.Freezing)

        compose.onNodeWithText("Freezing frame…").assertIsDisplayed()
        compose.onNodeWithText("Cancel").assertDoesNotExist()
    }
}
