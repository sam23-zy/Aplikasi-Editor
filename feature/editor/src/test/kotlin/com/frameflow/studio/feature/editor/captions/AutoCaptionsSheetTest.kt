package com.frameflow.studio.feature.editor.captions

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.engine.SpeechLanguage
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ai.EngineState
import com.frameflow.studio.core.model.ai.HearWith
import com.frameflow.studio.core.model.ai.KeyState
import com.frameflow.studio.feature.editor.AutoCaptionsUi
import com.frameflow.studio.feature.editor.RecordingActions
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class AutoCaptionsSheetTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()

    private val fourLanguages = listOf(
        SpeechLanguage("en-US", EngineState.READY),
        SpeechLanguage("ms-MY", EngineState.DOWNLOADABLE),
        SpeechLanguage("id-ID", EngineState.DOWNLOADABLE),
        SpeechLanguage("fr-FR", EngineState.UNAVAILABLE),
    )

    private var sheet by mutableStateOf(
        AutoCaptionsUi(languages = fourLanguages, selected = "en-US", replace = true, hasCaptions = false, downloading = emptyMap()),
    )

    private fun show() {
        compose.setContent { FrameflowTheme { AutoCaptionsSheet(sheet, actions = RecordingActions(calls)) } }
    }

    @Test
    fun languagesShowTheirState() {
        sheet = sheet.copy(downloading = mapOf("id-ID" to 0.45f))
        show()

        compose.onNodeWithText("Listens on this phone. The sound is not sent anywhere.").assertExists()
        compose.onNodeWithText("English").assertIsSelected()
        compose.onNodeWithText("Ready").assertExists()
        compose.onNodeWithText("45%").assertExists()
        compose.onNodeWithText("Not on this phone").assertExists()
        compose.onNodeWithText("Download").performClick()
        compose.onNodeWithText("French").assertIsNotEnabled().performClick()
        compose.onNodeWithText("Malay").assertIsNotSelected().performClick()

        assertEquals(listOf("downloadCaptionLanguage:ms-MY", "chooseCaptionLanguage:ms-MY"), calls)
    }

    @Test
    fun aFailedDownloadSaysSoInItsRow() {
        sheet = sheet.copy(downloadFailed = "ms-MY")
        show()

        compose.onNodeWithText("Malay").assertTextContains("The model could not be downloaded. Check the connection and try again.")
        compose.onAllNodesWithText("Download").assertCountEquals(2) // Malay can be tried again, beside Indonesian
    }

    @Test
    fun replaceToggleOnlyWithCaptions() {
        show()
        compose.onNodeWithText("Replace the captions already there").assertDoesNotExist()

        sheet = sheet.copy(hasCaptions = true)

        compose.onNodeWithText("Replace the captions already there").assertIsOn().performClick()
        assertEquals(listOf("replaceCaptions:false"), calls)
    }

    @Test
    fun startIsDisabledWithoutAUsableLanguage() {
        sheet = sheet.copy(languages = fourLanguages.map { it.copy(state = EngineState.UNAVAILABLE) }, selected = null)
        show()

        compose.onNodeWithText("Start").assertIsNotEnabled().performClick()
        assertEquals(emptyList(), calls)

        sheet = sheet.copy(languages = fourLanguages, selected = "en-US")
        compose.onNodeWithText("Start").assertIsEnabled().performClick()

        assertEquals(listOf("startAutoCaptions"), calls)
    }

    @Test
    fun theSoundCanBeHeardOnThePhoneOrByGroq() {
        show()

        compose.onNodeWithText("On this phone").assertIsSelected()
        compose.onNodeWithText("Groq").assertIsNotSelected().performClick()

        assertEquals(listOf("chooseHearWith:GROQ"), calls)
    }

    @Test
    fun groqWithoutAKeySaysWhereToAddOne() {
        sheet = sheet.copy(hearWith = HearWith.GROQ, groqKey = KeyState.NOT_SET)
        show()

        compose.onNodeWithText("Add your Groq key in Settings › AI providers.").assertExists()
        compose.onNodeWithText("Add key").performClick()
        compose.onNodeWithText("Start").assertIsNotEnabled()

        assertEquals(listOf("openAiProviders"), calls)
    }

    @Test
    fun aKeyToEnterAgainSaysSo() {
        sheet = sheet.copy(hearWith = HearWith.GROQ, groqKey = KeyState.ENTER_AGAIN)
        show()

        compose.onNodeWithText("Enter your Groq key again in Settings › AI providers.").assertExists()
    }

    @Test
    fun groqHearsEveryLanguageOrTellsItself() {
        sheet = sheet.copy(hearWith = HearWith.GROQ, groqKey = KeyState.SAVED)
        show()

        compose.onNodeWithText("Sends the sound to Groq (api.groq.com) with your key.").assertExists()
        compose.onNodeWithText("Ready").assertDoesNotExist()
        compose.onNodeWithText("Download").assertDoesNotExist()
        compose.onNodeWithText("French").assertIsEnabled().performClick()
        compose.onNodeWithText("Detect language").assertIsNotSelected().performClick()
        compose.onNodeWithText("Start").assertIsEnabled().performClick()

        assertEquals(listOf("chooseCaptionLanguage:fr-FR", "chooseCaptionLanguage:null", "startAutoCaptions"), calls)

        sheet = sheet.copy(selected = null)
        compose.onNodeWithText("Detect language").assertIsSelected()
    }
}
