package com.frameflow.studio.device

import android.graphics.Bitmap
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.services.storage.TestStorage
import kotlin.time.Duration.Companion.minutes
import com.frameflow.studio.core.ui.TestTags
import com.frameflow.studio.navigation.TopLevelDestination
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import com.frameflow.studio.feature.aistudio.R as AiStudioR
import com.frameflow.studio.feature.home.R as HomeR

/**
 * The Play listing's four phone screenshots, taken from the real app: Home, Templates, the editor
 * holding a project made from the first template, and AI Studio.
 *
 * It runs only when asked, with the instrumentation argument `screenshots=true`, and on its own.
 * The status bar is in demo mode (12:00, full battery, no notifications). The app is in English
 * and in its default dark theme, as every test starts from a freshly installed app. The PNGs go
 * into the test storage, which the Gradle task copies back into
 * `build/outputs/connected_android_test_additional_output`.
 */
@RunWith(AndroidJUnit4::class)
class StoreScreenshotsDeviceTest {
    @get:Rule(order = 0)
    val permissions = AppDevice.permissions()

    /** English, whatever language an earlier test left the app in (Android 13 and later keep it). */
    @get:Rule(order = 1)
    val english = object : ExternalResource() {
        override fun before() {
            AppDevice.shell("cmd locale set-app-locales ${AppDevice.target.packageName} --locales en-US")
        }
    }

    /** Four screens, each settled before it is taken, take a minute on an emulator: three are allowed. */
    @get:Rule(order = 2)
    val compose = appComposeRule(testTimeout = 3.minutes)

    @Test
    fun storeScreenshots() {
        assumeTrue("Runs only with screenshots=true", InstrumentationRegistry.getArguments().getString("screenshots") == "true")
        val media = AppDevice.seedMedia()
        demoMode(DEMO_ON)
        try {
            compose.openTemplates()
            save("store-2-templates")

            compose.firstTemplateIntoEditor(media)
            compose.waitForPreview()
            // Played from its first picture on: an emulator can take seconds to make the preview
            // ready, and a screenshot taken before then shows the stage black.
            compose.waitForStagePicture()
            // A moment in, the template's title has popped up over its first clip. Time passes for
            // the screen too (passTime), or the preview would not move on it while it plays.
            compose.onNodeWithTag(TestTags.EDITOR_PLAY).performClick()
            compose.passTime(PLAY_MS)
            compose.tapWhilePlaying(hasTestTag(TestTags.EDITOR_PLAY))
            save("store-3-editor")

            // Taken after the editor, so Home lists the project just made.
            val homeTab = hasTestTag(TestTags.tab(TopLevelDestination.HOME.name))
            var backs = 0
            while (compose.onAllNodes(homeTab).fetchSemanticsNodes().isEmpty() && backs++ < MAX_BACKS) compose.back()
            compose.openTab(TopLevelDestination.HOME)
            compose.waitFor(hasText(AppDevice.str(HomeR.string.home_see_all)), PROJECT_MS)
            save("store-1-home")

            compose.openTab(TopLevelDestination.AI_STUDIO)
            // The list, with its filters, is drawn once the phone's AI engines have answered.
            compose.waitFor(hasText(AppDevice.str(AiStudioR.string.ai_filter_all)), PROJECT_MS)
            save("store-4-ai-studio")
        } finally {
            demoMode(listOf("exit"))
        }
    }

    /** Saves the whole screen, status bar included, as `<name>.png`. */
    private fun save(name: String) {
        compose.waitForIdle()
        // Posters, thumbnails and video frames are drawn a moment after the screen is idle.
        compose.passTime(SETTLE_MS)
        val shot = checkNotNull(screenshot()) { "No screenshot for $name" }
        TestStorage().openOutputFile("$name.png").use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        shot.recycle()
    }

    private fun demoMode(commands: List<String>) {
        AppDevice.shell("settings put global sysui_demo_allowed 1")
        for (command in commands) AppDevice.shell("am broadcast -a com.android.systemui.demo -e command $command")
    }

    private companion object {
        const val SETTLE_MS = 2_000L
        const val MAX_BACKS = 3

        /** How long the editor plays before its screenshot. */
        const val PLAY_MS = 1_500L

        val DEMO_ON = listOf(
            "enter",
            "clock -e hhmm 1200",
            "battery -e level 100 -e plugged false",
            "notifications -e visible false",
            "network -e wifi show -e level 4",
            "network -e mobile hide",
        )
    }
}
