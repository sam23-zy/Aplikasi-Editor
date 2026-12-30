package com.frameflow.studio.feature.settings.ai

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.engine.UnavailableReason
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ai.AiEngine
import com.frameflow.studio.core.model.ai.EngineState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class AiOnPhoneScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()

    private val actions = object : AiOnPhoneActions {
        override fun download(engine: AiEngine) { calls += "download:$engine" }
        override fun downloadLanguage(tag: String) { calls += "language:$tag" }
        override fun openVoiceSettings() { calls += "voiceSettings" }
    }

    private val state = AiOnPhoneUiState(
        subjects = EngineRow(AiEngine.SUBJECTS, EngineState.READY),
        faces = EngineRow(AiEngine.FACES, EngineState.DOWNLOADABLE),
        speech = listOf(
            LanguageRow("en-US", EngineState.READY),
            LanguageRow("ms-MY", EngineState.DOWNLOADING, progress = 0.42f),
            LanguageRow("id-ID", EngineState.DOWNLOADABLE),
        ),
        voices = VoicesRow(engineName = "Speech Services", count = 3, state = EngineState.READY),
        loaded = true,
    )

    private fun show(shown: AiOnPhoneUiState = state) {
        compose.setContent { FrameflowTheme { AiOnPhoneContent(shown, actions, onBack = { calls += "back" }) } }
    }

    /** A row read as one item: its name and its state. */
    private fun row(title: String, state: String) = hasText(title) and hasText(state)

    private fun scrollTo(text: String) {
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text, substring = true))
    }

    @Test
    fun theNoteAndRowsAreShown() {
        show()

        compose.onNodeWithText("AI on this phone").assertIsDisplayed()
        compose.onNodeWithText("These run on your phone. Your photos, videos and sound don't leave it.").assertIsDisplayed()
        compose.onNode(row("Subject cut-out", "Ready")).assertIsDisplayed()
        compose.onNode(row("Face finding", "Downloads when first used")).assertIsDisplayed()
        compose.onNode(hasText("Download now") and hasClickAction()).performClick()
        scrollTo("English")
        compose.onNode(row("English", "Ready")).assertIsDisplayed()
        scrollTo("Malay")
        compose.onNode(row("Malay", "Downloading 42%")).assertIsDisplayed()
        scrollTo("Indonesian")
        compose.onNode(row("Indonesian", "Downloads when first used")).assertIsDisplayed()
        compose.onNode(hasText("Download") and hasClickAction()).performClick()

        assertEquals(listOf("download:FACES", "language:id-ID"), calls)
    }

    @Test
    fun unavailableRowsSayWhy() {
        show(
            state.copy(
                subjects = EngineRow(AiEngine.SUBJECTS, EngineState.UNAVAILABLE, UnavailableReason.PLAY_SERVICES_MISSING),
                faces = EngineRow(AiEngine.FACES, EngineState.UNAVAILABLE, UnavailableReason.NOT_SUPPORTED),
                speech = emptyList(),
                speechUnavailable = UnavailableReason.ANDROID_TOO_OLD,
            ),
        )

        compose.onNode(row("Subject cut-out", "Not available: Google Play services is missing or out of date")).assertIsDisplayed()
        compose.onNode(row("Face finding", "Not available: Not offered on this phone")).assertIsDisplayed()
        compose.onNode(hasText("Download now")).assertDoesNotExist()
        scrollTo("Android 12")
        compose.onNode(row("Auto captions and speech to text", "Not available: Needs Android 12 or later")).assertIsDisplayed()
    }

    @Test
    fun nanoRowShowsItsStatus() {
        show()

        compose.onNode(row("Gemini Nano (Auto Edit)", "Not available: Not offered on this phone")).assertIsDisplayed()
    }

    @Test
    fun aDownloadableNanoOffersTheDownload() {
        show(
            state.copy(
                faces = EngineRow(AiEngine.FACES, EngineState.READY),
                nano = EngineRow(AiEngine.GEMINI_NANO, EngineState.DOWNLOADABLE),
            ),
        )

        compose.onNode(row("Gemini Nano (Auto Edit)", "Downloads when first used")).assertIsDisplayed()
        compose.onNode(hasText("Download now") and hasClickAction()).performClick()

        assertEquals(listOf("download:GEMINI_NANO"), calls)
    }

    @Test
    fun downloadingNanoShowsProgress() {
        show(state.copy(nano = EngineRow(AiEngine.GEMINI_NANO, EngineState.DOWNLOADING, progress = 0.42f)))

        compose.onNode(row("Gemini Nano (Auto Edit)", "Downloading 42%")).assertIsDisplayed()
    }

    @Test
    fun voiceSettingsIsOffered() {
        show()

        scrollTo("Speech Services")
        compose.onNode(row("Speech Services", "3 offline voices")).assertIsDisplayed()
        compose.onNode(hasText("Voice settings") and hasClickAction()).performClick()

        assertEquals(listOf("voiceSettings"), calls)
    }
}
