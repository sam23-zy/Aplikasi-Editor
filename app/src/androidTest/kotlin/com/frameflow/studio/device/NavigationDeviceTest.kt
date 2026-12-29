package com.frameflow.studio.device

import android.app.Instrumentation
import android.content.Intent
import android.content.res.Configuration
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.frameflow.studio.MainActivity
import com.frameflow.studio.core.ui.TestTags
import com.frameflow.studio.navigation.TopLevelDestination
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.frameflow.studio.feature.aistudio.R as AiStudioR
import com.frameflow.studio.feature.home.R as HomeR
import com.frameflow.studio.feature.projects.R as ProjectsR
import com.frameflow.studio.feature.settings.R as SettingsR
import com.frameflow.studio.feature.templates.R as TemplatesR

/** Every tab, every Settings page and chooser, and the Settings that change the whole app. */
@RunWith(AndroidJUnit4::class)
class NavigationDeviceTest {
    @get:Rule(order = 0)
    val permissions = AppDevice.permissions()

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    private val device: UiDevice get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    @Test
    fun everyTabOpens() {
        for (tab in TopLevelDestination.entries) {
            compose.onNodeWithTag(TestTags.tab(tab.name)).performClick()
            waitFor(titleOf(tab))
        }
    }

    @Test
    fun everySettingsPageOpensAndBackReturns() {
        openSettings()
        val pages = listOf(
            SettingsR.string.settings_ai_on_phone to SettingsR.string.ai_on_phone_title,
            SettingsR.string.settings_ai_providers to SettingsR.string.ai_providers_title,
            SettingsR.string.settings_storage to SettingsR.string.storage_title,
            SettingsR.string.settings_privacy to SettingsR.string.privacy_title,
            SettingsR.string.settings_about to SettingsR.string.about_title,
        )
        for ((row, title) in pages) {
            openRow(AppDevice.str(row))
            waitFor(heading(AppDevice.str(title)))
            if (row == SettingsR.string.settings_about) {
                compose.onNode(hasText(AppDevice.str(SettingsR.string.about_licences)) and hasClickAction()).performClick()
                waitFor(heading(AppDevice.str(SettingsR.string.licences_title)))
                back()
                waitFor(heading(AppDevice.str(SettingsR.string.about_title)))
            }
            back()
            waitFor(heading(AppDevice.str(SettingsR.string.settings_title)))
            waitFor(hasText(AppDevice.str(row)))
        }

        val choices = listOf(
            SettingsR.string.settings_theme,
            SettingsR.string.settings_language,
            SettingsR.string.settings_resolution,
            SettingsR.string.settings_frame_rate,
            SettingsR.string.settings_aspect,
            SettingsR.string.settings_photo_duration,
            SettingsR.string.settings_video_format,
            SettingsR.string.settings_video_quality,
            SettingsR.string.settings_photo_format,
            SettingsR.string.settings_photo_quality,
        )
        for (row in choices) {
            openRow(AppDevice.str(row))
            waitFor(isDialog())
            back()
            waitGone(isDialog())
        }
    }

    @Test
    fun helpAndSupportSendsItsLink() {
        openSettings()
        val opened = CopyOnWriteArrayList<Intent>()
        // Answers in place of the browser, so the test never leaves the app.
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? =
                if (intent.action == Intent.ACTION_VIEW && intent.data?.scheme == "https") {
                    opened += intent
                    Instrumentation.ActivityResult(0, null)
                } else {
                    null
                }
        }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.addMonitor(monitor)
        try {
            openRow(AppDevice.str(SettingsR.string.settings_help))
            compose.waitUntil(5_000) { opened.isNotEmpty() }
            compose.waitForIdle()
            assertEquals(1, opened.size)
            assertEquals(AppDevice.str(SettingsR.string.settings_support_url), opened.single().dataString)
        } finally {
            instrumentation.removeMonitor(monitor)
        }
    }

    @Test
    fun themeSwitchesToLightAndBack() {
        openSettings()
        val theme = AppDevice.str(SettingsR.string.settings_theme)
        for (label in listOf(SettingsR.string.settings_theme_light, SettingsR.string.settings_theme_dark).map(AppDevice::str)) {
            openRow(theme)
            compose.onNode(hasText(label) and hasAnyAncestor(isDialog())).performClick()
            waitGone(isDialog())
            waitFor(hasText(theme) and hasText(label))
        }
    }

    @Test
    fun languageSwitchesToMalayAndBack() {
        openSettings()
        openRow(AppDevice.str(SettingsR.string.settings_language))
        compose.onNode(hasText(AppDevice.str(SettingsR.string.settings_language_malay)) and hasAnyAncestor(isDialog())).performClick()
        waitFor(heading(inLanguage("ms", SettingsR.string.settings_title)), LANGUAGE_TIMEOUT_MS)

        openRow(inLanguage("ms", SettingsR.string.settings_language))
        compose.onNode(hasText(AppDevice.str(SettingsR.string.settings_language_english)) and hasAnyAncestor(isDialog())).performClick()
        waitFor(heading(inLanguage("en", SettingsR.string.settings_title)), LANGUAGE_TIMEOUT_MS)
    }

    private fun openSettings() {
        compose.onNodeWithTag(TestTags.tab(TopLevelDestination.SETTINGS.name)).performClick()
        waitFor(heading(AppDevice.str(SettingsR.string.settings_title)))
    }

    /** Scrolls the Settings list to the row titled [title] and taps it. */
    private fun openRow(title: String) {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(title))
        compose.onNode(hasText(title) and hasClickAction()).performClick()
    }

    private fun back() {
        device.pressBack()
        compose.waitForIdle()
    }

    private fun titleOf(tab: TopLevelDestination): SemanticsMatcher = when (tab) {
        // Home shows the wordmark instead of a title.
        TopLevelDestination.HOME -> hasText(AppDevice.str(HomeR.string.home_wordmark))
        TopLevelDestination.PROJECTS -> heading(AppDevice.str(ProjectsR.string.projects_title))
        TopLevelDestination.AI_STUDIO -> heading(AppDevice.str(AiStudioR.string.ai_studio_title))
        TopLevelDestination.TEMPLATES -> heading(AppDevice.str(TemplatesR.string.templates_title))
        TopLevelDestination.SETTINGS -> heading(AppDevice.str(SettingsR.string.settings_title))
    }

    private fun heading(text: String): SemanticsMatcher = hasText(text) and isHeading()

    private fun inLanguage(tag: String, id: Int): String {
        val configuration = Configuration(AppDevice.target.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) }
        return AppDevice.target.createConfigurationContext(configuration).getString(id)
    }

    private fun waitFor(matcher: SemanticsMatcher, timeoutMs: Long = WAIT_MS) =
        compose.waitUntil(timeoutMs) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }

    private fun waitGone(matcher: SemanticsMatcher, timeoutMs: Long = WAIT_MS) =
        compose.waitUntil(timeoutMs) { compose.onAllNodes(matcher).fetchSemanticsNodes().isEmpty() }

    private companion object {
        const val WAIT_MS = 5_000L
        const val LANGUAGE_TIMEOUT_MS = 10_000L
    }
}
