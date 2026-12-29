package com.frameflow.studio.feature.aistudio.generate

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.cloud.CloudJob
import com.frameflow.studio.core.ai.cloud.CloudJobKind
import com.frameflow.studio.core.ai.cloud.CloudJobState
import com.frameflow.studio.core.ai.cloud.CloudOutput
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.KeyState
import java.io.File
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class MusicScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()

    private val actions = object : MusicActions {
        override fun setPrompt(text: String) { calls += "prompt:$text" }
        override fun setSeconds(seconds: Int) { calls += "seconds:$seconds" }
        override fun make() { calls += "make" }
        override fun allow() { calls += "allow" }
        override fun refuse() { calls += "refuse" }
        override fun cancel() { calls += "cancel" }
        override fun play() { calls += "play" }
        override fun stop() { calls += "stop" }
        override fun save() { calls += "save" }
        override fun discard() { calls += "discard" }
        override fun openAiProviders() { calls += "providers" }
    }

    private var state by mutableStateOf(MusicUiState(prompt = "calm piano", key = KeyState.SAVED))

    private fun show() = compose.setContent { FrameflowTheme { MusicContent(state, actions, onBack = { calls += "back" }) } }

    private fun job(state: CloudJobState) =
        CloudJob("job1", "music", CloudJobKind.MUSIC, AiProviderId.STABILITY, null, null, "calm piano", null, 0L, state)

    private fun done() = job(CloudJobState.Done(CloudOutput.FileResult(File("job1.mp3"), "audio/mpeg")))

    private fun button(text: String) = hasText(text) and hasClickAction()

    @Test
    fun thePromptCountsAndTheButtonMakes() {
        show()

        compose.onNodeWithText("Music generation").assertExists()
        compose.onNodeWithText("10 / 1000").assertExists()
        compose.onNodeWithText("Uses Stability AI").performScrollTo()
        compose.onNode(button("Make music")).performScrollTo().assertIsEnabled().performClick()
        compose.onNodeWithTag("music_prompt").performTextReplacement("rainy jazz")

        assertEquals(listOf("make", "prompt:rainy jazz"), calls)
    }

    @Test
    fun theLengthReadsAsMinutesAndSeconds() {
        state = state.copy(seconds = 95)
        show()

        compose.onNodeWithText("Length").assertExists()
        compose.onNodeWithText("1:35").assertExists()
        compose.onNodeWithContentDescription("Length")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "1:35"))
            .performSemanticsAction(SemanticsActions.SetProgress) { it(45.4f) }

        assertEquals(listOf("seconds:45"), calls)
    }

    @Test
    fun withoutAKeyItSaysWhereToAddOne() {
        state = state.copy(key = KeyState.NOT_SET)
        show()

        compose.onNode(button("Make music")).performScrollTo().assertIsNotEnabled()
        compose.onNode(button("Add key")).performScrollTo().performClick()

        assertEquals(listOf("providers"), calls)
    }

    @Test
    fun whileItRunsCancelStopsWaiting() {
        state = state.copy(job = job(CloudJobState.Running(null)))
        show()

        compose.onNode(button("Make music")).assertDoesNotExist()
        compose.onNodeWithText("Cancel stops waiting. Stability AI may still count this request.").performScrollTo()
        compose.onNode(button("Cancel")).performClick()

        assertEquals(listOf("cancel"), calls)
    }

    @Test
    fun aResultPlaysThenSavesOrIsDiscarded() {
        state = state.copy(job = done())
        show()

        compose.onNode(button("Play")).performScrollTo().performClick()
        state = state.copy(playing = true)
        compose.onNode(button("Stop")).performScrollTo().performClick()
        compose.onNode(button("Save to Music")).performScrollTo().performClick()
        compose.onNode(button("Discard")).performScrollTo().performClick()

        assertEquals(listOf("play", "stop", "save", "discard"), calls)
    }

    @Test
    fun whileSavingTheResultWaits() {
        state = state.copy(job = done(), saving = true)
        show()

        compose.onNode(button("Saving…")).performScrollTo().assertIsNotEnabled()
        compose.onNode(button("Discard")).performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun onceSavedItSaysWhereToFindIt() {
        state = state.copy(saved = true)
        show()

        compose.onNodeWithText("Saved to Music/FRAMEFLOW. It's in the music picker under Your music.").performScrollTo()
    }

    @Test
    fun resultHasAReportAction() {
        state = state.copy(job = done())
        show()

        compose.onNode(button("Report")).performScrollTo().performClick()

        compose.onNodeWithText("Report this result").assertExists()
        compose.onNodeWithText("Include my prompt").assertExists()
    }

    @Test
    fun consentIsAskedFirst() {
        state = state.copy(consent = true)
        show()

        compose.onNodeWithText("Send to Stability AI?").assertExists()
        compose.onNodeWithText("Allow and continue").performClick()

        assertEquals(listOf("allow"), calls)
    }
}
