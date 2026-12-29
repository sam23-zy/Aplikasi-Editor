package com.frameflow.studio.feature.aistudio.generate

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.cloud.CloudJob
import com.frameflow.studio.core.ai.cloud.CloudJobKind
import com.frameflow.studio.core.ai.cloud.CloudJobState
import com.frameflow.studio.core.ai.cloud.CloudOutput
import com.frameflow.studio.core.ai.cloud.VeoModel
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.KeyState
import com.frameflow.studio.core.model.ai.VideoAspect
import java.io.File
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class VideoScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()

    private val actions = object : VideoActions {
        override fun setPrompt(text: String) { calls += "prompt:$text" }
        override fun pickPhoto() { calls += "photo" }
        override fun setAspect(aspect: VideoAspect) { calls += "aspect:${aspect.ratio}" }
        override fun setSeconds(seconds: Int) { calls += "seconds:$seconds" }
        override fun openModels() { calls += "models" }
        override fun closeModels() { calls += "close" }
        override fun chooseModel(model: VeoModel?) { calls += "model:${model?.name}" }
        override fun make() { calls += "make" }
        override fun allow() { calls += "allow" }
        override fun refuse() { calls += "refuse" }
        override fun cancel() { calls += "cancel" }
        override fun save() { calls += "save" }
        override fun openAsProject() { calls += "project" }
        override fun discard() { calls += "discard" }
        override fun openAiProviders() { calls += "providers" }
    }

    private val veo31 = VeoModel("models/veo-3.1-generate-preview", "Veo 3.1")
    private val fast = VeoModel("models/veo-3.1-fast-generate-preview", "Veo 3.1 Fast")

    private var state by mutableStateOf(VideoUiState(prompt = "waves at dusk", key = KeyState.SAVED))

    private fun show() = compose.setContent { FrameflowTheme { VideoContent(state, actions, onBack = { calls += "back" }) } }

    private fun job(state: CloudJobState) =
        CloudJob("job1", "video", CloudJobKind.VIDEO, AiProviderId.GEMINI, null, null, "waves at dusk", null, 0L, state)

    private fun button(text: String) = hasText(text) and hasClickAction()

    private fun inDialog(text: String) = hasText(text) and hasAnyAncestor(isDialog())

    @Test
    fun videoGenerationAsksForWordsShapeAndLength() {
        show()

        compose.onNodeWithText("Video generation").assertExists()
        compose.onNode(button("Choose photo")).assertDoesNotExist()
        compose.onNodeWithText("13 / 1000").assertExists()
        compose.onNode(button("16:9")).performScrollTo().assertIsSelected()
        compose.onNode(button("9:16")).assertIsNotSelected().performClick()
        compose.onNode(button("8 s")).performScrollTo().assertIsSelected()
        compose.onNode(button("4 s")).performClick()
        compose.onNodeWithText("Uses Google Gemini API").performScrollTo()
        compose.onNode(button("Make video")).performScrollTo().assertIsEnabled().performClick()
        compose.onNodeWithTag("video_prompt").performTextReplacement("a fox")

        assertEquals(listOf("aspect:9:16", "seconds:4", "make", "prompt:a fox"), calls)
    }

    @Test
    fun photoToVideoAsksForAPhotoFirst() {
        state = state.copy(fromPhoto = true)
        show()

        compose.onNodeWithText("Photo to video").assertExists()
        compose.onNode(button("Make video")).performScrollTo().assertIsNotEnabled()
        compose.onNode(button("Choose photo")).performScrollTo().performClick()

        assertEquals(listOf("photo"), calls)
    }

    @Test
    fun aChosenPhotoIsShownAndCanBeChanged() {
        state = state.copy(fromPhoto = true, photoUri = "content://media/picker/0/photo/7")
        show()

        compose.onNodeWithContentDescription("The photo to start from").assertExists()
        compose.onNode(button("Change photo")).performScrollTo().performClick()
        compose.onNode(button("Make video")).performScrollTo().assertIsEnabled()

        assertEquals(listOf("photo"), calls)
    }

    @Test
    fun theModelRowSaysNewestAndOpensTheList() {
        show()

        compose.onNodeWithText("Model").performScrollTo()
        compose.onNodeWithText("Newest").assertExists()
        compose.onNode(button("Model")).performClick()

        assertEquals(listOf("models"), calls)
    }

    @Test
    fun theListNamesTheNewestAndPicksAnother() {
        state = state.copy(models = listOf(fast, veo31), pickingModel = true)
        show()

        compose.onNode(inDialog("Newest (Veo 3.1)")).assertExists()
        compose.onNode(inDialog("Veo 3.1")).assertExists()
        compose.onNode(inDialog("Veo 3.1 Fast")).performClick()

        assertEquals(listOf("model:${fast.name}"), calls)
    }

    @Test
    fun aPickedModelIsNamed() {
        state = state.copy(models = listOf(fast, veo31), choice = fast.name)
        show()

        compose.onNodeWithText("Veo 3.1 Fast").performScrollTo()
    }

    @Test
    fun whileTheListIsReadItSaysSo() {
        state = state.copy(loadingModels = true)
        show()

        compose.onNodeWithText("Reading the list…").performScrollTo()
    }

    @Test
    fun withoutAKeyItSaysWhereToAddOne() {
        state = state.copy(key = KeyState.NOT_SET)
        show()

        compose.onNode(button("Make video")).performScrollTo().assertIsNotEnabled()
        compose.onNode(button("Model")).performScrollTo().assertIsNotEnabled()
        compose.onNode(button("Add key")).performScrollTo().performClick()

        assertEquals(listOf("providers"), calls)
    }

    @Test
    fun whileItRunsCancelStopsWaiting() {
        state = state.copy(job = job(CloudJobState.Running(null)))
        show()

        compose.onNode(button("Make video")).assertDoesNotExist()
        compose.onNodeWithText("Cancel stops waiting. Google Gemini API may still count this request.").performScrollTo()
        compose.onNode(button("Cancel")).performClick()

        assertEquals(listOf("cancel"), calls)
    }

    @Test
    fun aFinishedVideoIsSavedOpenedOrDiscarded() {
        state = state.copy(job = job(CloudJobState.Done(CloudOutput.FileResult(File("job1-1.mp4"), "video/mp4"))))
        show()

        compose.onNodeWithContentDescription("The video made").assertExists()
        compose.onNode(button("Save to Movies")).performScrollTo().performClick()
        compose.onNode(button("Open as project")).performScrollTo().performClick()
        compose.onNode(button("Discard")).performScrollTo().performClick()

        assertEquals(listOf("save", "project", "discard"), calls)
    }

    @Test
    fun consentIsAskedFirst() {
        state = state.copy(consent = true)
        show()

        compose.onNodeWithText("Send to Google Gemini API?").assertExists()
        compose.onNodeWithText("Allow and continue").performClick()

        assertEquals(listOf("allow"), calls)
    }

    @Test
    fun resultHasAReportAction() {
        state = state.copy(job = job(CloudJobState.Done(CloudOutput.FileResult(File("job1-1.mp4"), "video/mp4"))))
        show()

        compose.onNode(button("Report")).performScrollTo().performClick()

        compose.onNodeWithText("Report this result").assertExists()
    }
}
