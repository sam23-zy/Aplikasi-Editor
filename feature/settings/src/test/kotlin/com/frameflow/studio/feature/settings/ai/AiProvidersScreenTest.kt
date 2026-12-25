package com.frameflow.studio.feature.settings.ai

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.AiProviderId.GEMINI
import com.frameflow.studio.core.model.ai.AiProviderId.GROQ
import com.frameflow.studio.core.model.ai.AiProviderId.STABILITY
import com.frameflow.studio.core.model.ai.GroqModel
import com.frameflow.studio.core.model.ai.KeyState
import com.frameflow.studio.core.model.ai.ProviderAccount
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class AiProvidersScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()
    private val opened = mutableListOf<String>()

    private val actions = object : AiProvidersActions {
        override fun enterKey(provider: AiProviderId) { calls += "enter:$provider" }
        override fun saveKey(text: String) { calls += "save:$text" }
        override fun cancelKey() { calls += "cancelKey" }
        override fun removeKey(provider: AiProviderId) { calls += "remove:$provider" }
        override fun test(provider: AiProviderId) { calls += "test:$provider" }
        override fun setAllowed(provider: AiProviderId, allowed: Boolean) { calls += "allowed:$provider:$allowed" }
        override fun allow() { calls += "allow" }
        override fun refuse() { calls += "refuse" }
        override fun setLimit(provider: AiProviderId, limit: Int?) { calls += "limit:$provider:$limit" }
        override fun setGroqModel(model: GroqModel) { calls += "model:$model" }
    }

    private val state = AiProvidersUiState(
        rows = listOf(
            ProviderRow(GROQ, ProviderAccount(KeyState.SAVED, allowed = true, limit = 25, usedThisMonth = 3)),
            ProviderRow(STABILITY, ProviderAccount()),
            ProviderRow(GEMINI, ProviderAccount(KeyState.ENTER_AGAIN, usedThisMonth = 4)),
        ),
    )

    private fun show(shown: AiProvidersUiState = state) {
        val handler = object : UriHandler {
            override fun openUri(uri: String) { opened += uri }
        }
        compose.setContent {
            CompositionLocalProvider(LocalUriHandler provides handler) {
                FrameflowTheme { AiProvidersContent(shown, actions, onBack = { calls += "back" }) }
            }
        }
    }

    private fun scrollToTag(tag: String) {
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag(tag))
    }

    private fun scrollTo(text: String) {
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text, substring = true))
    }

    @Test
    fun aSavedKeyShowsTestAndRemoveAndAnUnreadableOneAsksAgain() {
        show()

        compose.onNodeWithText("Captions and speech to text").assertIsDisplayed()
        compose.onNodeWithText("3 of 25 requests this month").assertExists()
        compose.onNodeWithTag("test_GROQ").assertExists()
        compose.onNodeWithTag("remove_GROQ").assertExists()
        compose.onNodeWithTag("test_STABILITY").assertDoesNotExist()
        compose.onNodeWithTag("remove_STABILITY").assertDoesNotExist()
        scrollTo("Video from words or a photo (Veo)")
        compose.onNodeWithText("Enter your key again").assertExists()
        compose.onNodeWithText("4 requests this month").assertExists()
    }

    @Test
    fun getAKeyOpensTheProvidersPage() {
        show()

        scrollToTag("get_key_STABILITY")
        compose.onNodeWithTag("get_key_STABILITY").performClick()

        assertEquals(listOf("https://platform.stability.ai/account/keys"), opened)
    }

    @Test
    fun theButtonsAskTheViewModel() {
        show()

        compose.onNodeWithTag("test_GROQ").performClick()
        scrollToTag("enter_key_STABILITY")
        compose.onNodeWithTag("enter_key_STABILITY").performClick()

        assertEquals(listOf("test:GROQ", "enter:STABILITY"), calls)
    }

    @Test
    fun removingAKeyAsksFirst() {
        show()

        compose.onNodeWithTag("remove_GROQ").performClick()
        compose.onNodeWithText("Remove your Groq key?").assertIsDisplayed()
        assertEquals(emptyList(), calls)
        compose.onNodeWithText("Remove").performClick()

        assertEquals(listOf("remove:GROQ"), calls)
    }

    @Test
    fun theSwitchAndTheLimitAndTheModelAreChosen() {
        show()

        compose.onNodeWithTag("allowed_GROQ").performClick()
        compose.onNodeWithTag("limit_GROQ").performClick()
        compose.onNode(hasText("Off") and hasAnyAncestor(isDialog())).performClick()
        compose.onNodeWithTag("model_GROQ").performClick()
        compose.onNode(hasText("Whisper large v3 (more accurate)") and hasAnyAncestor(isDialog())).performClick()

        assertEquals(listOf("allowed:GROQ:false", "limit:GROQ:null", "model:LARGE"), calls)
    }

    @Test
    fun theDialogsFollowTheState() {
        show(state.copy(asking = GEMINI))
        compose.onNodeWithText("Send to Google Gemini API?").assertIsDisplayed()
        compose.onNodeWithText("Allow and continue").performClick()
        assertEquals(listOf("allow"), calls)
    }

    @Test
    fun theKeyDialogOpensForTheProviderBeingEntered() {
        show(state.copy(entering = STABILITY, keyRefused = true))
        compose.onNodeWithText("Stability AI key").assertIsDisplayed()
        compose.onNodeWithText("That doesn't look like a key", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(listOf("cancelKey"), calls)
    }
}
