package com.frameflow.studio.feature.aistudio.speech

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.engine.AiFailure
import com.frameflow.studio.core.ai.engine.SpeechLanguage
import com.frameflow.studio.core.ai.speech.Paragraph
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.EngineState
import com.frameflow.studio.core.model.ai.HearWith
import com.frameflow.studio.core.model.ai.KeyState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class SpeechToTextScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()

    private val actions = object : SpeechToTextActions {
        override fun chooseFile() { calls += "chooseFile" }
        override fun chooseLanguage(tag: String?) { calls += "language:$tag" }
        override fun chooseHearWith(choice: HearWith) { calls += "hearWith:$choice" }
        override fun allow() { calls += "allow" }
        override fun refuse() { calls += "refuse" }
        override fun openAiProviders() { calls += "openAiProviders" }
        override fun cancel() { calls += "cancel" }
        override fun retry() { calls += "retry" }
        override fun copy() { calls += "copy" }
        override fun share() { calls += "share" }
        override fun saveText() { calls += "saveText" }
        override fun saveSubtitles() { calls += "saveSubtitles" }
    }

    private val languages = listOf(SpeechLanguage("en-US", EngineState.READY), SpeechLanguage("ms-MY", EngineState.DOWNLOADABLE))

    private var state by mutableStateOf(SpeechToTextUiState(languages = languages, selected = "en-US", phase = SpeechToTextPhase.Choosing))

    private fun show() {
        compose.setContent { FrameflowTheme { SpeechToTextContent(state, actions, onBack = { calls += "back" }) } }
    }

    @Test
    fun paragraphsShowTheirTimes() {
        state = state.copy(phase = SpeechToTextPhase.Done(listOf(Paragraph(0, "Hello there."), Paragraph(65_000_000, "Second part"))))
        show()

        compose.onNodeWithText("0:00").assertIsDisplayed()
        compose.onNodeWithText("Hello there.").assertIsDisplayed()
        compose.onNodeWithText("1:05").assertIsDisplayed()
        compose.onNodeWithText("Second part").assertIsDisplayed()
    }

    @Test
    fun copyShareAndSaveAreOffered() {
        state = state.copy(phase = SpeechToTextPhase.Done(listOf(Paragraph(0, "Hello there."))))
        show()

        compose.onNodeWithText("Copy").performClick()
        compose.onNodeWithText("Share").performClick()
        compose.onNodeWithText("Save as text").performClick()
        compose.onNodeWithText("Save as subtitles").performClick()

        assertEquals(listOf("copy", "share", "saveText", "saveSubtitles"), calls)
    }

    @Test
    fun choosingOffersAFileAndTheLanguages() {
        show()

        compose.onNodeWithText("English").assertIsSelected()
        compose.onNodeWithText("Malay").performClick()
        compose.onNodeWithText("Choose a file").performClick()

        assertEquals(listOf("language:ms-MY", "chooseFile"), calls)
    }

    @Test
    fun aLanguageNotYetOnThePhoneSaysItIsDownloadedFirst() {
        state = state.copy(selected = "ms-MY")
        show()

        compose.onNodeWithText("The Malay speech model is downloaded first.").assertIsDisplayed()
    }

    @Test
    fun listeningShowsItsShareAndCancel() {
        state = state.copy(phase = SpeechToTextPhase.Listening(0.37f, downloading = false))
        show()

        compose.onNodeWithText("Listening… 37%").assertIsDisplayed()
        compose.onNodeWithText("Choose a file").assertDoesNotExist()
        compose.onNodeWithText("Cancel").performClick()

        state = state.copy(phase = SpeechToTextPhase.Listening(0.4f, downloading = true))
        compose.onNodeWithText("Downloading the speech model… 40%").assertIsDisplayed()

        assertEquals(listOf("cancel"), calls)
    }

    @Test
    fun whatWentWrongIsSaid() {
        state = state.copy(phase = SpeechToTextPhase.NoSpeech)
        show()
        compose.onNodeWithText("No speech found").assertIsDisplayed()
        compose.onNodeWithText("Choose another file").performClick()

        state = state.copy(phase = SpeechToTextPhase.TooLong)
        compose.onNodeWithText("Speech to text can listen to up to 60 minutes at a time.").assertIsDisplayed()

        state = state.copy(phase = SpeechToTextPhase.Failed(AiFailure.ENGINE_FAILED))
        compose.onNodeWithText("Try again").performClick()

        state = state.copy(phase = SpeechToTextPhase.Failed(AiFailure.UNREADABLE))
        compose.onNodeWithText("The file could not be read.").assertIsDisplayed()
        compose.onNodeWithText("Choose another file").performClick()

        assertEquals(listOf("chooseFile", "retry", "chooseFile"), calls)
    }

    private val groq = state.copy(hearWith = HearWith.GROQ, groqKey = KeyState.SAVED, groqLanguages = listOf("en-US", "ms-MY", "fr-FR"))

    @Test
    fun theFileCanBeHeardOnThePhoneOrByGroq() {
        show()

        compose.onNodeWithText("On this phone").assertIsSelected()
        compose.onNodeWithText("Groq").performClick()

        assertEquals(listOf("hearWith:GROQ"), calls)
    }

    @Test
    fun groqHearsEveryLanguageOrTellsItself() {
        state = groq
        show()

        compose.onNodeWithText("Detect language").performClick()
        compose.onNodeWithText("French").performClick()
        compose.onNodeWithText("The Malay speech model is downloaded first.").assertDoesNotExist()

        state = groq.copy(selected = null)
        compose.onNodeWithText("Detect language").assertIsSelected()
        assertEquals(listOf("language:null", "language:fr-FR"), calls)
    }

    @Test
    fun groqWithoutAKeySaysWhereToAddOne() {
        state = groq.copy(groqKey = KeyState.NOT_SET)
        show()

        compose.onNodeWithText("Add your Groq key in Settings › AI providers.").assertIsDisplayed()
        compose.onNodeWithText("Add key").performClick()

        assertEquals(listOf("openAiProviders"), calls)
    }

    @Test
    fun listeningWithGroqSaysCancelMayStillCount() {
        state = groq.copy(phase = SpeechToTextPhase.Listening(0.5f, downloading = false, provider = AiProviderId.GROQ))
        show()

        compose.onNodeWithText("Cancel stops waiting. Groq may still count this request.").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()

        assertEquals(listOf("cancel"), calls)
    }

    @Test
    fun aGroqRefusalSaysWhyAndWhereToFixIt() {
        state = groq.copy(phase = SpeechToTextPhase.CloudFailed(CloudError.KeyRejected))
        show()
        compose.onNodeWithText("Groq didn't accept your key. Check it in Settings › AI providers.").assertIsDisplayed()
        compose.onNodeWithText("Open AI providers").performClick()

        state = groq.copy(phase = SpeechToTextPhase.CloudFailed(CloudError.TimedOut))
        compose.onNodeWithText("Groq didn't answer in time. Try again.").assertIsDisplayed()
        compose.onNodeWithText("Try again").performClick()

        state = groq.copy(phase = SpeechToTextPhase.CloudFailed(CloudError.TooLarge))
        compose.onNodeWithText("Choose another file").performClick()

        assertEquals(listOf("openAiProviders", "retry", "chooseFile"), calls)
    }

    @Test
    fun groqIsAskedForBeforeTheFileIsSent() {
        state = groq.copy(consent = true)
        show()

        compose.onNodeWithText("Send to Groq?").assertIsDisplayed()
        compose.onNodeWithText("Allow and continue").performClick()
        compose.onNodeWithText("Cancel").performClick()

        assertEquals(listOf("allow", "refuse"), calls)
    }
}
