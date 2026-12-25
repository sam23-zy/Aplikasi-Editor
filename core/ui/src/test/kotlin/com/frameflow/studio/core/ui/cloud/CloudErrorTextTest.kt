package com.frameflow.studio.core.ui.cloud

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CloudErrorTextTest {
    @get:Rule
    val compose = createComposeRule()

    private val errors: List<CloudError> = listOf(
        CloudError.NoInternet,
        CloudError.TimedOut,
        CloudError.KeyRejected,
        CloudError.NoCredits,
        CloudError.TooManyRequests(30),
        CloudError.TooManyRequests(null),
        CloudError.ContentFiltered,
        CloudError.TooLarge,
        CloudError.ProviderMessage("Bad prompt"),
        CloudError.ProviderTrouble,
        CloudError.UnexpectedAnswer,
        CloudError.NoKey,
        CloudError.EnterKeyAgain,
        CloudError.NeedsConsent,
        CloudError.LimitReached(25),
        CloudError.Unreadable,
        CloudError.NotEnoughMemory,
        CloudError.NoSpace,
    )

    @Test
    fun everyErrorHasItsOwnMessage() {
        compose.setContent {
            FrameflowTheme {
                Column { errors.forEachIndexed { i, error -> Text(cloudErrorText(error, AiProviderId.STABILITY), Modifier.testTag("e$i")) } }
            }
        }

        val shown = errors.indices.map { i ->
            compose.onNodeWithTag("e$i").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString("") { it.text }
        }

        assertEquals(shown.size, shown.toSet().size)
        assertTrue(shown.none { it.isBlank() })
        assertTrue("30" in shown[errors.indexOf(CloudError.TooManyRequests(30))])
        assertTrue("Bad prompt" in shown[errors.indexOf(CloudError.ProviderMessage("Bad prompt"))])
        assertTrue("25" in shown[errors.indexOf(CloudError.LimitReached(25))])
        assertTrue("Stability AI" in shown[errors.indexOf(CloudError.NoCredits)])
    }
}
