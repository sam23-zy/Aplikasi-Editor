package com.frameflow.studio.feature.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.ThemeMode
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class SettingsContentTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()

    private val loaded = SettingsUiState(
        loaded = true,
        resolutions = listOf(ResolutionPreset.P720, ResolutionPreset.P1080),
        frameRates = listOf(24, 25, 30, 60),
    )

    private fun show(state: SettingsUiState = loaded) {
        compose.setContent {
            FrameflowTheme {
                SettingsContent(
                    state = state,
                    versionName = "0.1.0-preview",
                    onThemeChange = { calls += "theme:$it" },
                    onLanguageChange = { calls += "language:$it" },
                    onResolutionChange = { calls += "resolution:$it" },
                    onFrameRateChange = { calls += "fps:$it" },
                    onAspectChange = { calls += "aspect:$it" },
                    onPhotoDurationChange = { calls += "photo:$it" },
                    onOpenStorage = { calls += "storage" },
                    onOpenPrivacy = { calls += "privacy" },
                    onOpenHelp = { calls += "help" },
                    onOpenAbout = { calls += "about" },
                )
            }
        }
    }

    private fun row(title: String, value: String) = hasText(title) and hasText(value) and hasClickAction()

    private fun scrollTo(title: String) {
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(title) and hasClickAction())
    }

    private fun option(label: String) = compose.onNode(hasText(label) and isSelectable())

    @Test
    fun eachSettingShowsItsCurrentValue() {
        show()

        compose.onNode(row("Theme", "Dark")).assertIsDisplayed()
        compose.onNode(row("App language", "System default")).assertIsDisplayed()
        compose.onNode(row("Resolution", "1080p (Full HD)")).assertIsDisplayed()
        compose.onNode(row("Frame rate", "30 fps")).assertIsDisplayed()
        compose.onNode(row("Aspect ratio", "Auto (matches the first clip)")).assertIsDisplayed()
        scrollTo("Photo length")
        compose.onNode(row("Photo length", "3 seconds")).assertIsDisplayed()
    }

    @Test
    fun choosingAThemeAsksForItAndCloses() {
        show()

        compose.onNode(row("Theme", "Dark")).performClick()
        compose.onNode(isDialog()).assertIsDisplayed()
        option("Dark").assertIsSelected()
        option("Light").performClick()

        assertEquals(listOf("theme:LIGHT"), calls)
        compose.onNode(isDialog()).assertDoesNotExist()
    }

    @Test
    fun everyDialogMarksTheCurrentChoiceAndClosesOnceOneIsMade() {
        show(
            loaded.copy(
                theme = ThemeMode.LIGHT,
                language = AppLanguage.MALAY,
                resolution = ResolutionPreset.P720,
                frameRate = 60,
                aspect = AspectChoice.R21_9,
                photoDurationMs = 8_000,
            ),
        )
        // The row, the current value it shows and the dialog marks, and the option to choose.
        val dialogs = listOf(
            Triple("Theme", "Light", "Dark"),
            Triple("App language", "Bahasa Melayu", "English"),
            Triple("Resolution", "720p (HD)", "1080p (Full HD)"),
            Triple("Frame rate", "60 fps", "24 fps"),
            Triple("Aspect ratio", "21:9 Cinema", "1:1 Square"),
            Triple("Photo length", "8 seconds", "2 seconds"),
        )

        for ((title, current, choice) in dialogs) {
            scrollTo(title)
            compose.onNode(row(title, current)).performClick()
            option(current).assertIsSelected()
            option(choice).assertIsNotSelected()
            option(choice).performClick()
            compose.onNode(isDialog()).assertDoesNotExist()
        }

        assertEquals(listOf("theme:DARK", "language:ENGLISH", "resolution:P1080", "fps:24", "aspect:R1_1", "photo:2000"), calls)
    }

    @Test
    fun cancelLeavesTheSettingAlone() {
        show()

        compose.onNode(row("Theme", "Dark")).performClick()
        compose.onNodeWithText("Cancel").performClick()

        assertEquals(emptyList(), calls)
        compose.onNode(isDialog()).assertDoesNotExist()
    }

    @Test
    fun languagesAreListedInTheirOwnNames() {
        show()

        compose.onNode(row("App language", "System default")).performClick()
        option("System default").assertIsSelected()
        option("English").assertExists()
        option("Bahasa Melayu").assertExists()
        option("Bahasa Indonesia").performClick()

        assertEquals(listOf("language:INDONESIAN"), calls)
    }

    @Test
    fun onlyResolutionsTheDeviceCanEncodeAreOffered() {
        show()

        compose.onNode(row("Resolution", "1080p (Full HD)")).performClick()
        option("720p (HD)").assertExists()
        option("1440p (2K)").assertDoesNotExist()
        option("2160p (4K)").assertDoesNotExist()
        option("720p (HD)").performClick()

        assertEquals(listOf("resolution:P720"), calls)
    }

    @Test
    fun onlyFrameRatesTheDeviceCanEncodeAreOffered() {
        show()

        compose.onNode(row("Frame rate", "30 fps")).performClick()
        option("50 fps").assertDoesNotExist()
        option("60 fps").performClick()

        assertEquals(listOf("fps:60"), calls)
    }

    @Test
    fun aspectAndPhotoLengthCanBeChosen() {
        show()

        compose.onNode(row("Aspect ratio", "Auto (matches the first clip)")).performClick()
        option("9:16 Portrait").performClick()
        scrollTo("Photo length")
        compose.onNode(row("Photo length", "3 seconds")).performClick()
        option("5 seconds").performClick()

        assertEquals(listOf("aspect:R9_16", "photo:5000"), calls)
    }

    @Test
    fun newProjectSettingsSayWhenTheyApply() {
        show()

        scrollTo("Photo length")
        // Photo length also applies to photos added to existing projects.
        compose.onNodeWithText("Applies to projects you create, and photos you add, from now on", substring = true).assertExists()
        compose.onNodeWithText("export, which arrives in Phase 3", substring = true).assertExists()
    }

    @Test
    fun storagePrivacyHelpAndAboutOpen() {
        show()

        for (title in listOf("Storage", "Privacy", "Help & support", "About FRAMEFLOW Studio")) {
            scrollTo(title)
            compose.onNode(hasText(title) and hasClickAction()).performClick()
        }

        assertEquals(listOf("storage", "privacy", "help", "about"), calls)
        compose.onNodeWithText("Version 0.1.0-preview").assertExists()
    }

    @Test
    fun storageAndPrivacyShareOneSection() {
        show()

        scrollTo("Privacy")

        compose.onNode(hasText("Storage & privacy") and isHeading()).assertExists()
        compose.onNode(hasText("Storage") and isHeading()).assertDoesNotExist()
        // Privacy is not under About: About heads only Help & support and About FRAMEFLOW Studio.
        scrollTo("About FRAMEFLOW Studio")
        compose.onAllNodes(hasText("About") and isHeading()).fetchSemanticsNodes().let { assertEquals(1, it.size) }
    }

    @Test
    fun nothingIsShownBeforeTheSettingsAreRead() {
        show(SettingsUiState())

        compose.onNode(hasText("Theme") and hasClickAction()).assertDoesNotExist()
    }

    @Test
    fun theCurrentChoicesAreShownForEveryValue() {
        show(
            loaded.copy(
                theme = ThemeMode.SYSTEM,
                language = AppLanguage.MALAY,
                resolution = ResolutionPreset.P720,
                frameRate = 24,
                aspect = AspectChoice.R21_9,
                photoDurationMs = 1_000,
            ),
        )

        compose.onNode(row("Theme", "System default")).assertExists()
        compose.onNode(row("App language", "Bahasa Melayu")).assertExists()
        compose.onNode(row("Resolution", "720p (HD)")).assertExists()
        compose.onNode(row("Frame rate", "24 fps")).assertExists()
        compose.onNode(row("Aspect ratio", "21:9 Cinema")).assertExists()
        scrollTo("Photo length")
        compose.onNode(row("Photo length", "1 second")).assertExists()
    }
}
