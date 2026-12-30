package com.frameflow.studio.feature.settings.ai

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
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
import com.frameflow.studio.core.ai.cloud.GeminiModel
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.AiProviderId.GEMINI
import com.frameflow.studio.core.model.ai.AiProviderId.GROQ
import com.frameflow.studio.core.model.ai.AiProviderId.STABILITY
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.CloudUse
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
        override fun setAllowed(provider: AiProviderId, use: CloudUse, allowed: Boolean) {
            calls += "allowed:$provider:$use:$allowed"
            // As the view model does: turning a switch on asks for that use's consent.
            if (allowed) live?.let { it.value = it.value.copy(asking = provider, askingUse = use) }
        }
        override fun allow() { calls += "allow" }
        override fun refuse() { calls += "refuse" }
        override fun setLimit(provider: AiProviderId, limit: Int?) { calls += "limit:$provider:$limit" }
        override fun setGroqModel(model: GroqModel) { calls += "model:$model" }
        override fun chooseAutoEditModel() { calls += "chooseModel" }
        override fun setAutoEditModel(name: String) { calls += "setModel:$name" }
        override fun closeModelChoice() { calls += "closeModels" }
    }

    /** The state [showLive] draws, changed by the actions as the view model would. */
    private var live: MutableState<AiProvidersUiState>? = null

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

    private fun showLive(shown: AiProvidersUiState) {
        val holder = mutableStateOf(shown)
        live = holder
        compose.setContent { FrameflowTheme { AiProvidersContent(holder.value, actions, onBack = {}) } }
    }

    private val flash = GeminiModel("models/gemini-3.0-flash", "Gemini 3.0 Flash", 65_536)
    private val pro = GeminiModel("models/gemini-2.5-pro", "Gemini 2.5 Pro", 65_536)

    private val withGeminiKey = state.copy(
        rows = listOf(
            ProviderRow(GROQ, ProviderAccount(KeyState.SAVED, allowed = true, limit = 25, usedThisMonth = 3)),
            ProviderRow(STABILITY, ProviderAccount()),
            ProviderRow(GEMINI, ProviderAccount(KeyState.SAVED, allowed = true, autoEditAllowed = false)),
        ),
    )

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

        assertEquals(listOf("allowed:GROQ:GENERAL:false", "limit:GROQ:null", "model:LARGE"), calls)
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

    @Test
    fun geminiShowsTwoAllowedSwitchesAndTheModelRow() {
        show(withGeminiKey)

        scrollToTag("model_auto_edit_GEMINI")
        compose.onNodeWithTag("allowed_GEMINI").assertExists()
        compose.onNodeWithTag("allowed_GEMINI_AUTO_EDIT").assertExists()
        compose.onNodeWithTag("model_auto_edit_GEMINI").assertExists()
        compose.onNodeWithText("Video (Veo)").assertExists()
        compose.onNodeWithText("Model for Auto Edit").assertExists()
        compose.onNodeWithText("Chosen when you first use Auto Edit").assertExists()
        compose.onNodeWithTag("allowed_GROQ_AUTO_EDIT").assertDoesNotExist()
    }

    @Test
    fun withoutAGeminiKeyThereIsNoModelToChoose() {
        show()

        scrollToTag("allowed_GEMINI_AUTO_EDIT")
        compose.onNodeWithTag("allowed_GEMINI").assertExists()
        compose.onNodeWithTag("model_auto_edit_GEMINI").assertDoesNotExist()
    }

    @Test
    fun theAutoEditSwitchOpensItsConsent() {
        showLive(withGeminiKey)

        scrollToTag("allowed_GEMINI_AUTO_EDIT")
        compose.onNodeWithTag("allowed_GEMINI_AUTO_EDIT").performClick()

        compose.onNodeWithText("Small pictures from your clips (not the whole videos) and their sound", substring = true).assertIsDisplayed()
        assertEquals(listOf("allowed:GEMINI:AUTO_EDIT:true"), calls)
        compose.onNodeWithText("Allow and continue").performClick()
        assertEquals(listOf("allowed:GEMINI:AUTO_EDIT:true", "allow"), calls)
    }

    @Test
    fun theVideoSwitchTakesBackOnlyVideo() {
        show(withGeminiKey)

        scrollToTag("allowed_GEMINI")
        compose.onNodeWithTag("allowed_GEMINI").performClick()

        assertEquals(listOf("allowed:GEMINI:GENERAL:false"), calls)
    }

    @Test
    fun theModelRowReadsTheList() {
        show(withGeminiKey.copy(autoEditModel = "Gemini 3.0 Flash"))

        scrollToTag("model_auto_edit_GEMINI")
        compose.onNodeWithText("Gemini 3.0 Flash").assertExists()
        compose.onNodeWithTag("model_auto_edit_GEMINI").performClick()

        assertEquals(listOf("chooseModel"), calls)
    }

    @Test
    fun theModelChoiceSavesThePick() {
        show(withGeminiKey.copy(autoEditModel = "Gemini 3.0 Flash", modelChoice = listOf(pro, flash)))

        compose.onNode(hasText("Model for Auto Edit") and hasAnyAncestor(isDialog())).assertIsDisplayed()
        compose.onNode(hasText("Gemini 2.5 Pro") and hasAnyAncestor(isDialog())).performClick()

        assertEquals(listOf("setModel:models/gemini-2.5-pro"), calls)
    }

    @Test
    fun aListThatFailedSaysWhy() {
        show(withGeminiKey.copy(modelsError = CloudError.NoInternet))

        scrollToTag("model_auto_edit_GEMINI")
        compose.onNodeWithText("No internet connection.").assertExists()
    }

    private val note = "Cloud features use your own key with each provider. Nothing is sent until you allow it."

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun focusOnGeminiScrollsToIt() {
        // As the page opens: the providers are read first, then the list is drawn.
        val holder = mutableStateOf(AiProvidersUiState())
        compose.setContent { FrameflowTheme { AiProvidersContent(holder.value, actions, onBack = {}, focus = "GEMINI") } }
        compose.runOnIdle { holder.value = state }

        compose.onNodeWithTag("enter_key_GEMINI").assertIsDisplayed()
        compose.onNodeWithTag("get_key_GEMINI").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun theFocusScrollsOnlyOnce() {
        val holder = mutableStateOf(state)
        compose.setContent { FrameflowTheme { AiProvidersContent(holder.value, actions, onBack = {}, focus = "GEMINI") } }
        compose.onNodeWithTag("enter_key_GEMINI").assertIsDisplayed()

        scrollTo(note)
        compose.runOnIdle {
            holder.value = state.copy(
                rows = state.rows.map { if (it.provider == GEMINI) it.copy(account = it.account.copy(usedThisMonth = 5)) else it },
            )
        }

        compose.onNodeWithText(note).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun anUnknownFocusIsIgnored() {
        compose.setContent { FrameflowTheme { AiProvidersContent(state, actions, onBack = {}, focus = "NOT_A_PROVIDER") } }

        compose.onNodeWithText(note).assertIsDisplayed()
    }
}
