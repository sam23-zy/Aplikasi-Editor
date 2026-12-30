package com.frameflow.studio.core.ui.cloud

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudUse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ConsentDialogTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun theDialogNamesTheHostAndTheCredits() {
        var allowed = false
        compose.setContent { FrameflowTheme { ConsentDialog(AiProviderId.GEMINI, onAllow = { allowed = true }, onCancel = {}) } }

        compose.onNodeWithText("Send to Google Gemini API?").assertExists()
        compose.onNodeWithText("generativelanguage.googleapis.com", substring = true).assertExists()
        compose.onNodeWithText("credits", substring = true).assertExists()
        compose.onNodeWithText("Allow and continue").performClick()

        assertTrue(allowed)
    }

    @Test
    fun autoEditConsentSaysWhatIsSent() {
        compose.setContent { FrameflowTheme { ConsentDialog(AiProviderId.GEMINI, use = CloudUse.AUTO_EDIT, onAllow = {}, onCancel = {}) } }

        compose.onNodeWithText("Send to Google Gemini API?").assertExists()
        compose.onNodeWithText("Small pictures from your clips (not the whole videos) and their sound", substring = true).assertExists()
        compose.onNodeWithText("Google may use what you send to improve its products, and people may review it.", substring = true).assertExists()
        compose.onNodeWithText("terms and privacy policy apply", substring = true).assertExists()
        // The video consent's words are not the ones shown.
        compose.onNodeWithText("to make a video", substring = true).assertDoesNotExist()
    }

    @Test
    fun cancelAllowsNothing() {
        var allowed = false
        var cancelled = false
        compose.setContent { FrameflowTheme { ConsentDialog(AiProviderId.GROQ, onAllow = { allowed = true }, onCancel = { cancelled = true }) } }

        compose.onNodeWithText("api.groq.com", substring = true).assertExists()
        compose.onNodeWithText("Cancel").performClick()

        assertTrue(cancelled)
        assertEquals(false, allowed)
    }

    @Test
    fun theKeyDialogHidesTheKeyAndSaysWhenItIsRefused() {
        var saved: String? = null
        compose.setContent { FrameflowTheme { KeyEntryDialog(AiProviderId.STABILITY, refused = true, onSave = { saved = it }, onCancel = {}) } }

        compose.onNodeWithText("Stability AI key").assertExists()
        compose.onNodeWithText("never backed up", substring = true).assertExists()
        compose.onNodeWithText("doesn't look like a key", substring = true).assertExists()
        compose.onNodeWithText("Save").assertIsNotEnabled()
        val field = compose.onNodeWithContentDescription("Paste your key")
        field.performTextInput("sk-abcdefgh")
        // The key is drawn as dots, and the field is marked as a password for accessibility services.
        val shown = field.fetchSemanticsNode().config
        val drawn = mutableListOf<TextLayoutResult>()
        shown[SemanticsActions.GetTextLayoutResult].action?.invoke(drawn)
        assertEquals("•".repeat(11), drawn.single().layoutInput.text.text)
        assertTrue(SemanticsProperties.Password in shown)
        compose.onNodeWithText("Save").assertIsEnabled().performClick()

        assertEquals("sk-abcdefgh", saved)
    }
}
