package com.frameflow.studio.feature.aistudio.voice

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.engine.OfflineVoice
import com.frameflow.studio.core.ai.engine.VoiceList
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class VoiceoverScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()

    private val actions = object : VoiceoverActions {
        override fun preview(text: String, voiceId: String, speed: Float, pitch: Float) { calls += "preview:$text:$voiceId" }
        override fun stop() { calls += "stop" }
        override fun saveToMusic(text: String, voiceId: String, speed: Float, pitch: Float) { calls += "save:$text:$voiceId" }
        override fun openVoiceSettings() { calls += "voiceSettings" }
    }

    private val voices = VoiceList(
        engineName = "Speech engine",
        voices = listOf(OfflineVoice("en-1", "en-US", "English (United States) 1"), OfflineVoice("ms-1", "ms-MY", "Malay (Malaysia) 1")),
    )

    private var state by mutableStateOf(VoiceoverUiState(voices = voices, voiceId = "en-1"))

    private fun show() {
        compose.setContent { FrameflowTheme { VoiceoverContent(state, actions, onBack = { calls += "back" }) } }
    }

    @Test
    fun theControlsAndSaveToMusicAreThere() {
        show()

        compose.onNodeWithText("Voiceover").assertIsDisplayed()
        compose.onNodeWithTag("voice_text").performTextInput("Welcome to the bay")
        compose.onNodeWithContentDescription("Malay (Malaysia) 1").performClick()
        compose.onNodeWithContentDescription("Speed").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Pitch").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Preview").performClick()
        compose.onNodeWithText("Save to Music").performClick()

        assertEquals(listOf("preview:Welcome to the bay:ms-1", "save:Welcome to the bay:ms-1"), calls)
    }

    @Test
    fun noVoiceOffersVoiceSettings() {
        state = VoiceoverUiState(voices = VoiceList(engineName = null, voices = emptyList()))
        show()

        compose.onNodeWithText("No voice on this phone").assertIsDisplayed()
        compose.onNodeWithText("Voice settings").performClick()

        assertEquals(listOf("voiceSettings"), calls)
    }

    @Test
    fun whileSavingTheButtonWaits() {
        state = state.copy(saving = true)
        show()
        compose.onNodeWithTag("voice_text").performTextInput("Hello")

        compose.onNodeWithText("Saving…").assertIsNotEnabled()
    }

    @Test
    fun whileSpeakingPreviewBecomesStop() {
        state = state.copy(speaking = true)
        show()

        compose.onNodeWithText("Stop").performClick()

        assertEquals(listOf("stop"), calls)
    }
}
