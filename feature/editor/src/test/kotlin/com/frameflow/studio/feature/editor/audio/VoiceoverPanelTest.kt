package com.frameflow.studio.feature.editor.audio

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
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
import com.frameflow.studio.feature.editor.EditorTool
import com.frameflow.studio.feature.editor.EditorTools
import com.frameflow.studio.feature.editor.EditorUiState
import com.frameflow.studio.feature.editor.RecordingActions
import com.frameflow.studio.feature.editor.VoiceoverUi
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class VoiceoverPanelTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()

    private val voices = VoiceList(
        engineName = "Speech engine",
        voices = listOf(
            OfflineVoice("en-1", "en-US", "English (United States) 1"),
            OfflineVoice("en-2", "en-US", "English (United States) 2"),
            OfflineVoice("ms-1", "ms-MY", "Malay (Malaysia) 1"),
        ),
    )

    private var state by mutableStateOf(EditorUiState(tool = EditorTool.VOICEOVER, voiceover = VoiceoverUi(voices, voiceId = "ms-1", speaking = false)))

    private fun show() {
        compose.setContent { FrameflowTheme { EditorTools(state = state, actions = RecordingActions(calls)) } }
    }

    @Test
    fun controlsAreThere() {
        show()

        compose.onNodeWithTag("voice_text").assertIsDisplayed()
        compose.onNodeWithText("0 / 2000").assertIsDisplayed()
        compose.onNodeWithText("English (United States)").assertIsDisplayed()
        compose.onNodeWithContentDescription("Malay (Malaysia) 1").assertIsSelected()
        compose.onNodeWithContentDescription("English (United States) 2").performClick()
        compose.onNodeWithContentDescription("Speed").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Pitch").performScrollTo().assertIsDisplayed()

        compose.onNodeWithTag("voice_text").performTextInput("Welcome to the bay")
        compose.onNodeWithText("18 / 2000").assertIsDisplayed()
        compose.onNodeWithText("Preview").performScrollTo().performClick()
        compose.onNodeWithText("Add").performScrollTo().performClick()

        assertEquals(
            listOf("previewVoiceover:Welcome to the bay:en-2:1.0:1.0", "addVoiceover:Welcome to the bay:en-2:1.0:1.0"),
            calls,
        )
    }

    @Test
    fun addIsDisabledWithoutText() {
        show()

        compose.onNodeWithText("Add").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Preview").performScrollTo().assertIsNotEnabled()

        compose.onNodeWithTag("voice_text").performTextInput("   ")
        compose.onNodeWithText("Add").performScrollTo().assertIsNotEnabled()

        compose.onNodeWithTag("voice_text").performTextInput("Hi")
        compose.onNodeWithText("Add").performScrollTo().assertIsEnabled()
    }

    @Test
    fun whileSpeakingPreviewBecomesStop() {
        state = state.copy(voiceover = state.voiceover!!.copy(speaking = true))
        show()

        compose.onNodeWithText("Stop").performScrollTo().performClick()

        assertEquals(listOf("stopVoiceover"), calls)
    }
}
