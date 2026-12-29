package com.frameflow.studio.feature.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** About, Privacy and Open-source licences. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class InfoPagesTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()
    private val appInfo = AppInfo(versionName = "0.1.0-preview", versionCode = 42, buildType = "preview", commit = "3f34619")

    @Test
    fun aboutShowsTheVersionAndBuild() {
        compose.setContent {
            FrameflowTheme { AboutContent(appInfo, onBack = { calls += "back" }, onOpenLicences = { calls += "licences" }) }
        }

        compose.onNode(hasText("Version") and hasText("0.1.0-preview")).assertIsDisplayed()
        compose.onNode(hasText("Build") and hasText("42 · preview · 3f34619")).assertIsDisplayed()
        compose.onNode(hasText("Open-source licences") and hasClickAction()).performClick()
        compose.onNode(hasContentDescription("Back") and hasClickAction()).performClick()

        assertEquals(listOf("licences", "back"), calls)
    }

    @Test
    fun privacySaysWhatIsKeptAndThatNothingIsTracked() {
        compose.setContent { FrameflowTheme { PrivacyContent(onBack = { calls += "back" }) } }

        compose.onNodeWithText("Privacy").assertIsDisplayed()
        compose.onNodeWithText("never moved, copied or changed", substring = true).assertExists()
        compose.onNodeWithText("doesn't track you or show ads", substring = true).assertExists()
    }

    @Test
    fun privacySaysWhatCloudAiSendsAndWhere() {
        compose.setContent { FrameflowTheme { PrivacyContent(onBack = {}) } }

        compose.onNodeWithText("only for the cloud AI features you turn on", substring = true).assertExists()
        compose.onNodeWithText("leave it only when you use a cloud AI feature", substring = true).assertExists()
        compose.onNodeWithText("Cloud AI").performScrollTo()
        compose.onNodeWithText("encrypted on this phone with the Android Keystore", substring = true).assertExists()
        compose.onNodeWithText("7 days", substring = true).assertExists()
        compose.onNodeWithText("never uploaded", substring = true).assertDoesNotExist()
        compose.onNodeWithText("run on the phone.", substring = true).assertDoesNotExist()
    }

    @Test
    fun privacySaysWhatAReportHolds() {
        compose.setContent { FrameflowTheme { PrivacyContent(onBack = {}) } }

        compose.onNodeWithText("Reports").performScrollTo()
        compose.onNodeWithText("opens a report page in your browser", substring = true).assertExists()
        compose.onNodeWithText("with your prompt only if you tick it", substring = true).assertExists()
        compose.onNodeWithText("never holds the result itself, a key or a file name", substring = true).assertExists()
        compose.onNodeWithText("nothing is sent until you send that page", substring = true).assertExists()
        compose.onNodeWithText("A report on GitHub is public.", substring = true).assertExists()
    }

    @Test
    fun privacyMentionsPlayServicesAndMlKit() {
        compose.setContent { FrameflowTheme { PrivacyContent(onBack = {}) } }

        compose.onNodeWithText("Google Play services downloads the on-device AI models", substring = true).assertExists()
        compose.onNodeWithText("ML Kit", substring = true).assertExists()
        compose.onNodeWithText("never your photos, videos or sound", substring = true).assertExists()
        compose.onNodeWithText("never connects to the internet", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Nothing is sent anywhere", substring = true).assertDoesNotExist()
    }

    @Test
    fun licencesNameEveryLicenceAndShowItsText() {
        compose.setContent { FrameflowTheme { LicencesContent(onBack = { calls += "back" }) } }

        val list = compose.onNode(hasScrollToNodeAction())
        for (licence in listOf("Apache License 2.0", "MIT License", "BSD 3-Clause License")) {
            list.performScrollToNode(hasText(licence) and isHeading())
        }
        compose.onNodeWithText("Checker Framework", substring = true).assertExists()
        compose.onNodeWithText("Protocol Buffers", substring = true).assertExists()

        list.performScrollToNode(hasText("Show the Apache License 2.0"))
        compose.onNode(hasText("Show the Apache License 2.0") and hasClickAction()).performClick()
        compose.waitForIdle()
        list.performScrollToNode(hasText("TERMS AND CONDITIONS FOR USE, REPRODUCTION, AND DISTRIBUTION", substring = true))
        compose.onNodeWithText("TERMS AND CONDITIONS FOR USE, REPRODUCTION, AND DISTRIBUTION", substring = true).assertIsDisplayed()
    }

    @Test
    fun theBundledFontAndIconsAreCreditedWithTheirLicences() {
        compose.setContent { FrameflowTheme { LicencesContent(onBack = {}) } }

        val list = compose.onNode(hasScrollToNodeAction())
        list.performScrollToNode(hasText("Material Symbols icons", substring = true))
        list.performScrollToNode(hasText("SIL Open Font License 1.1") and isHeading())
        compose.onNodeWithText("Geist and Geist Mono, by Vercel", substring = true).assertExists()

        list.performScrollToNode(hasText("Show the SIL Open Font License 1.1"))
        compose.onNode(hasText("Show the SIL Open Font License 1.1") and hasClickAction()).performClick()
        compose.waitForIdle()
        list.performScrollToNode(hasText("Copyright (c) 2023 Vercel, in collaboration with basement.studio", substring = true))
    }

    @Test
    fun theOpenFontLicenceNamesTheDisplayFonts() {
        compose.setContent { FrameflowTheme { LicencesContent(onBack = {}) } }

        val list = compose.onNode(hasScrollToNodeAction())
        list.performScrollToNode(hasText("SIL Open Font License 1.1") and isHeading())
        compose.onNodeWithText("Bebas Neue", substring = true).assertExists()
        compose.onNodeWithText("Monoton", substring = true).assertExists()

        list.performScrollToNode(hasText("Show the SIL Open Font License 1.1"))
        compose.onNode(hasText("Show the SIL Open Font License 1.1") and hasClickAction()).performClick()
        compose.waitForIdle()
        list.performScrollToNode(hasText("Copyright © 2010 by Dharma Type", substring = true))
        list.performScrollToNode(hasText("Copyright (c) 2011 by vernon adams", substring = true))
        list.performScrollToNode(hasText("SIL OPEN FONT LICENSE Version 1.1", substring = true))
    }

    @Test
    fun licenceTextReadsAsParagraphsNotAsTheFilesShortLines() {
        compose.setContent { FrameflowTheme { LicencesContent(onBack = {}) } }

        val list = compose.onNode(hasScrollToNodeAction())
        list.performScrollToNode(hasText("Show the MIT License"))
        compose.onNode(hasText("Show the MIT License") and hasClickAction()).performClick()
        compose.waitForIdle()

        // The file breaks the line after "obtaining a copy".
        list.performScrollToNode(hasText("obtaining a copy of this software", substring = true))
    }
}
