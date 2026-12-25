package com.frameflow.studio.feature.editor.work

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.activity.ComponentDialog
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.cloud.CloudJobKind
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ai.AiProviderId
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowDialog

@RunWith(AndroidJUnit4::class)
class WorkDialogsTest {
    @get:Rule
    val compose = createComposeRule()

    private var cancels = 0
    private var leaves = 0
    private var nowMillis = 0L

    private fun show(work: EditorWork) {
        compose.setContent { FrameflowTheme { WorkDialog(work, onCancel = { cancels++ }, onLeave = { leaves++ }, nowMillis = { nowMillis }) } }
    }

    private fun cloud(kind: CloudJobKind, progress: Float? = null, provider: AiProviderId = AiProviderId.GROQ) =
        EditorWork.Cloud("job1", kind, provider, progress, startedAtMillis = 1_000_000L)

    @Test
    fun aCloudJobShowsHowLongItHasWaitedAndThatItMayStillCount() {
        nowMillis = 1_065_000L
        show(cloud(CloudJobKind.CAPTIONS))

        compose.onNodeWithText("Making captions with Groq").assertIsDisplayed()
        compose.onNodeWithText("1:05").assertIsDisplayed()
        compose.onNodeWithText("Cancel stops waiting. Groq may still count this request.").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()

        assertEquals(1, cancels)
    }

    @Test
    fun aMeasuredCloudJobShowsItsPercentage() {
        show(cloud(CloudJobKind.CAPTIONS, progress = 0.4f))

        compose.onNodeWithText("40%").assertIsDisplayed()
        compose.onNode(
            SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo(0.4f, 0f..1f)),
        ).assertExists()
    }

    @Test
    fun eachPhotoJobSaysWhatItIsDoing() {
        var work by mutableStateOf(cloud(CloudJobKind.ERASE, provider = AiProviderId.STABILITY))
        compose.setContent { FrameflowTheme { WorkDialog(work, onCancel = {}, onLeave = {}, nowMillis = { nowMillis }) } }

        compose.onNodeWithText("Erasing with Stability AI").assertIsDisplayed()
        work = cloud(CloudJobKind.UPSCALE, provider = AiProviderId.STABILITY)
        compose.onNodeWithText("Upscaling with Stability AI").assertIsDisplayed()
        work = cloud(CloudJobKind.ENHANCE, provider = AiProviderId.STABILITY)
        compose.onNodeWithText("Enhancing with Stability AI").assertIsDisplayed()
    }

    @Test
    fun backLeavesTheEditorWhileACloudJobRuns() {
        show(cloud(CloudJobKind.CAPTIONS))
        compose.runOnIdle { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()

        assertEquals(1, leaves)
        assertEquals(0, cancels, "the paid request is not given up")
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
