package com.frameflow.studio.feature.autoedit

import android.view.Window
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogWindowProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.autoedit.AutoEditEngines
import com.frameflow.studio.core.ai.autoedit.NanoAvailability
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The gate before Auto Edit's gallery: nothing until the AIs are known, then the gallery or "Auto Edit needs AI". */
@RunWith(AndroidJUnit4::class)
class AutoEditStartTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()
    private val engines = mutableStateOf<AutoEditEngines?>(null)

    private fun show(initial: AutoEditEngines?) {
        engines.value = initial
        compose.setContent {
            FrameflowTheme {
                AutoEditStart(
                    engines = engines.value,
                    onPick = { calls += "pick" },
                    onConnectGemini = { calls += "connect" },
                    onClose = { calls += "close" },
                )
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun drawsNothingUntilKnown() {
        show(null)

        compose.onRoot().onChildren().assertCountEquals(0)
        compose.onNodeWithTag("auto_edit_needs_ai").assertDoesNotExist()
        assertEquals(emptyList(), calls)
    }

    @Test
    fun withAiItPicksOnce() {
        show(null)

        compose.runOnIdle { engines.value = GEMINI }
        compose.waitForIdle()
        assertEquals(listOf("pick"), calls)

        // Still AI, whichever: the answers that follow redraw the gate but pick nothing more.
        compose.runOnIdle { engines.value = NANO_TO_DOWNLOAD }
        compose.waitForIdle()
        compose.runOnIdle { engines.value = GEMINI.copy(nano = NanoAvailability.READY) }
        compose.waitForIdle()

        assertEquals(listOf("pick"), calls)
        compose.onNodeWithTag("auto_edit_needs_ai").assertDoesNotExist()
    }

    @Test
    fun geminiNanoStillToDownloadIsAiToo() {
        show(NANO_TO_DOWNLOAD)

        assertEquals(listOf("pick"), calls)
        compose.onNodeWithTag("auto_edit_needs_ai").assertDoesNotExist()
    }

    @Test
    fun withoutAiItShowsTheNeedsAiContent() {
        show(NO_AI)

        compose.onNodeWithTag("auto_edit_needs_ai").assertIsDisplayed()
        compose.onNode(hasText("Auto Edit needs AI") and isHeading()).assertIsDisplayed()
        compose.onNodeWithText(
            "Auto Edit is made by Gemini with your own key, or by Gemini Nano on phones that have it. This phone doesn't have Gemini Nano.",
        ).assertIsDisplayed()
        assertEquals(emptyList(), calls, "no gallery without AI")
    }

    @Test
    fun connectGeminiAndCloseAreWired() {
        show(NO_AI)

        compose.onNodeWithTag("auto_edit_connect_gemini").performClick()
        compose.onNode(hasText("Close") and hasClickAction()).performClick()

        assertEquals(listOf("connect", "close"), calls)
    }

    @Test
    fun theDialogThatHoldsTheGateAddsNoDimOfItsOwn() {
        var window: Window? = null
        compose.setContent {
            FrameflowTheme {
                Dialog(onDismissRequest = {}) {
                    val view = LocalView.current
                    SideEffect { window = (view.parent as DialogWindowProvider).window }
                    AutoEditStart(engines = null, onPick = {}, onConnectGemini = {}, onClose = {})
                }
            }
        }
        compose.waitForIdle()

        // Home or AI Studio stays as it is while the AIs are found and on the way to the gallery; the
        // sheet's own scrim is the only dim, as for every other sheet.
        assertEquals(0f, assertNotNull(window).attributes.dimAmount)
    }

    private companion object {
        val GEMINI = AutoEditEngines(gemini = true, geminiModel = "Gemini 3.0 Flash", nano = NanoAvailability.NOT_ON_THIS_PHONE)
        val NANO_TO_DOWNLOAD = AutoEditEngines(gemini = false, geminiModel = null, nano = NanoAvailability.DOWNLOAD_FIRST)
        val NO_AI = AutoEditEngines(gemini = false, geminiModel = null, nano = NanoAvailability.NOT_ON_THIS_PHONE)
    }
}
