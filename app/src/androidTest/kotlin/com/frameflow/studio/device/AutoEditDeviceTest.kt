package com.frameflow.studio.device

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.navigation.TopLevelDestination
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.frameflow.studio.feature.aistudio.R as AiStudioR
import com.frameflow.studio.feature.home.R as HomeR

/**
 * Auto Edit is made by AI only. The app has no Gemini key here and the emulators have no Gemini
 * Nano, so Auto Edit asks for AI before any gallery, opens AI providers at Gemini's key, and AI
 * Studio says it requires an API.
 */
@RunWith(AndroidJUnit4::class)
class AutoEditDeviceTest {
    @get:Rule(order = 0)
    val permissions = AppDevice.permissions()

    @get:Rule(order = 1)
    val compose = appComposeRule()

    @Test
    fun withoutAKeyAutoEditAsksForAi() {
        compose.onNode(hasText(AppDevice.str(HomeR.string.home_tool_auto_edit)) and hasClickAction()).performScrollTo().performClick()
        compose.waitFor(hasTestTag(NEEDS_AI))

        compose.onNode(hasTestTag(CONNECT_GEMINI)).performClick()
        compose.waitFor(hasTestTag(GEMINI_KEY))
        compose.onNode(hasTestTag(GEMINI_KEY)).assertIsDisplayed()

        // The gate left as AI providers opened, so Back returns Home.
        compose.back()
        compose.openTab(TopLevelDestination.AI_STUDIO)
        val autoEdit = hasText(AppDevice.str(AiStudioR.string.ai_feature_auto_edit)) and
            hasText(AppDevice.str(AiStudioR.string.ai_status_requires_api))
        compose.waitFor(hasScrollToNodeAction())
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(autoEdit)
        compose.onNode(autoEdit).assertIsDisplayed()
    }

    private companion object {
        const val NEEDS_AI = "auto_edit_needs_ai"
        const val CONNECT_GEMINI = "auto_edit_connect_gemini"
        const val GEMINI_KEY = "enter_key_GEMINI"
    }
}
