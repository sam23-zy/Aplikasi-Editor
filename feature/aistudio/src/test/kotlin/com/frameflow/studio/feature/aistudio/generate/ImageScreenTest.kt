package com.frameflow.studio.feature.aistudio.generate

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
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
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.ImageAspect
import com.frameflow.studio.core.model.ai.ImageStyle
import com.frameflow.studio.core.model.ai.KeyState
import com.frameflow.studio.core.testing.TestPng
import java.io.File
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class ImageScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val tmp = TemporaryFolder()

    private val calls = mutableListOf<String>()

    private val actions = object : ImageActions {
        override fun setPrompt(text: String) { calls += "prompt:$text" }
        override fun setAspect(aspect: ImageAspect) { calls += "aspect:$aspect" }
        override fun setNegative(text: String) { calls += "negative:$text" }
        override fun setStyle(style: ImageStyle?) { calls += "style:$style" }
        override fun make() { calls += "make" }
        override fun allow() { calls += "allow" }
        override fun refuse() { calls += "refuse" }
        override fun cancel() { calls += "cancel" }
        override fun save() { calls += "save" }
        override fun openAsProject() { calls += "open" }
        override fun discard() { calls += "discard" }
        override fun openAiProviders() { calls += "providers" }
    }

    private var state by mutableStateOf(ImageUiState(prompt = "a lighthouse", key = KeyState.SAVED))

    private fun show() = compose.setContent { FrameflowTheme { ImageContent(state, actions, onBack = { calls += "back" }) } }

    private fun job(state: CloudJobState) =
        CloudJob("job1", "image", CloudJobKind.IMAGE, AiProviderId.STABILITY, null, null, "a lighthouse", null, 0L, state)

    private fun button(text: String) = hasText(text) and hasClickAction()

    @Test
    fun thePromptCountsAndTheButtonMakes() {
        show()

        compose.onNodeWithText("Image generation").assertExists()
        compose.onNodeWithText("12 / 1000").assertExists()
        compose.onNodeWithText("Uses Stability AI").performScrollTo()
        compose.onNode(button("Make image")).performScrollTo().assertIsEnabled().performClick()
        compose.onNodeWithTag("image_prompt").performTextReplacement("a harbour")

        assertEquals(listOf("make", "prompt:a harbour"), calls)
    }

    @Test
    fun theShapeIsOneOfSix() {
        show()

        compose.onNodeWithText("1:1").assertIsSelected()
        for (ratio in listOf("16:9", "9:16", "4:5", "3:2", "2:3")) compose.onNodeWithText(ratio).assertExists()
        compose.onNodeWithText("16:9").performClick()

        assertEquals(listOf("aspect:WIDE"), calls)
    }

    @Test
    fun theStyleIsChosenFromAList() {
        show()

        compose.onNodeWithText("None").assertExists()
        compose.onNodeWithText("Style").performScrollTo().performClick()
        for (name in listOf("Photographic", "Digital art", "Anime", "Comic book", "Fantasy art", "Analog film", "Neon punk", "3D model", "Pixel art", "Line art")) {
            compose.onNode(hasText(name) and hasAnyAncestor(isDialog())).assertExists()
        }
        compose.onNode(hasText("Cinematic") and hasAnyAncestor(isDialog())).performClick()

        assertEquals(listOf("style:CINEMATIC"), calls)
        compose.onNode(isDialog()).assertDoesNotExist()
    }

    @Test
    fun leaveOutIsItsOwnField() {
        show()

        compose.onNodeWithText("Leave out (optional)").performScrollTo()
        compose.onNodeWithTag("image_negative").performTextReplacement("fog")

        assertEquals(listOf("negative:fog"), calls)
    }

    @Test
    fun withoutAKeyItSaysWhereToAddOne() {
        state = state.copy(key = KeyState.NOT_SET)
        show()

        compose.onNode(button("Make image")).performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Add key").performClick()

        assertEquals(listOf("providers"), calls)
    }

    @Test
    fun whileItRunsCancelStopsWaiting() {
        state = state.copy(job = job(CloudJobState.Running(null)))
        show()

        compose.onNode(button("Make image")).assertDoesNotExist()
        compose.onNodeWithText("Cancel stops waiting. Stability AI may still count this request.").performScrollTo()
        compose.onNode(button("Cancel")).performScrollTo().performClick()

        assertEquals(listOf("cancel"), calls)
    }

    @Test
    fun aResultOffersSaveOpenAndDiscard() {
        val file = File(tmp.root, "job1-1.png").also { TestPng.write(it, 64, 64) }
        state = state.copy(job = job(CloudJobState.Done(CloudOutput.FileResult(file, "image/png"))))
        show()

        compose.onNode(button("Make image")).assertDoesNotExist()
        compose.onNode(button("Save to Pictures")).performScrollTo().performClick()
        compose.onNode(button("Open as project")).performScrollTo().performClick()
        compose.onNode(button("Discard")).performScrollTo().performClick()

        assertEquals(listOf("save", "open", "discard"), calls)
    }

    @Test
    fun whileSavingTheResultWaits() {
        val file = File(tmp.root, "job1-1.png").also { TestPng.write(it, 64, 64) }
        state = state.copy(job = job(CloudJobState.Done(CloudOutput.FileResult(file, "image/png"))), saving = true)
        show()

        compose.onNode(button("Saving…")).performScrollTo().assertIsNotEnabled()
        compose.onNode(button("Open as project")).assertIsNotEnabled()
        compose.onNode(button("Discard")).assertIsNotEnabled()
    }

    @Test
    fun consentIsAskedFirst() {
        state = state.copy(consent = true)
        show()

        compose.onNodeWithText("Send to Stability AI?").assertExists()
        compose.onNodeWithText("Allow and continue").performClick()

        assertEquals(listOf("allow"), calls)
    }

    @Test
    fun resultHasAReportAction() {
        val file = File(tmp.root, "job1-1.png").also { TestPng.write(it, 64, 64) }
        state = state.copy(job = job(CloudJobState.Done(CloudOutput.FileResult(file, "image/png"))))
        show()

        compose.onNode(button("Report")).performScrollTo().performClick()

        compose.onNodeWithText("Report this result").assertExists()
    }
}
