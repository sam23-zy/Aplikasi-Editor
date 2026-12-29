package com.frameflow.studio.feature.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.capabilities.EncoderCatalog
import com.frameflow.studio.core.model.ThemeMode
import com.frameflow.studio.core.model.VideoCodec
import com.frameflow.studio.core.testing.FakeSettingsRepository
import java.io.IOException
import kotlin.test.assertEquals
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class SettingsScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private object SystemLanguage : LanguageController {
        override fun current() = AppLanguage.SYSTEM

        override fun apply(language: AppLanguage) = Unit
    }

    private object H264Only : EncoderCatalog {
        override fun has(codec: VideoCodec) = codec == VideoCodec.H264

        override fun supports(codec: VideoCodec, width: Int, height: Int, frameRate: Int) = has(codec)

        override fun bitrateRange(codec: VideoCodec): IntRange? = null

        override fun hasBothKinds(codec: VideoCodec) = false

        override fun softwareOnly(): EncoderCatalog = this
    }

    @Test
    fun aChoiceThatCannotBeSavedSaysSoAndTheSavedOneStays() {
        val settings = FakeSettingsRepository().apply { writeFailure = IOException("No space left on device") }
        val viewModel = SettingsViewModel(settings, SystemLanguage, { _, _, _ -> true }, H264Only, FakeAppNotifications(), Dispatchers.Unconfined)
        compose.setContent {
            FrameflowTheme {
                SettingsScreen(viewModel, versionName = "0.1.0", onOpenAiOnPhone = {}, onOpenAiProviders = {}, onOpenStorage = {}, onOpenPrivacy = {}, onOpenAbout = {})
            }
        }

        compose.onNode(hasText("Theme") and hasText("Dark") and hasClickAction()).performClick()
        compose.onNode(hasText("Light") and isSelectable()).performClick()

        compose.onNodeWithText("Couldn't save that change. Free up some space and try again.").assertIsDisplayed()
        compose.onNode(hasText("Theme") and hasText("Dark") and hasClickAction()).assertIsDisplayed()
        assertEquals(ThemeMode.DARK, settings.settings.value.themeMode)
    }
}
