package com.frameflow.studio

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.core.os.LocaleListCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlin.test.assertEquals
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The language chosen in Settings becomes the app's own language (Android 13+ keeps it in the system). */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class, qualifiers = "w400dp-h860dp")
class AppLanguageSettingTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    @After
    fun followTheSystemAgain() {
        compose.runOnUiThread { AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList()) }
    }

    private fun choose(language: String) {
        compose.onNode(hasText("Settings") and isTab).performClick()
        compose.onNode(hasText("App language") and isButton).performClick()
        compose.onNode(hasText(language) and isSelectable()).performClick()
    }

    @Test
    fun choosingMalaySetsTheAppLanguage() {
        choose("Bahasa Melayu")

        assertEquals("ms", AppCompatDelegate.getApplicationLocales().toLanguageTags())
        compose.onNode(hasText("Bahasa Melayu") and isButton).assertExists()
    }

    @Test
    fun choosingSystemDefaultFollowsTheDeviceAgain() {
        choose("Bahasa Indonesia")
        compose.onNode(hasText("App language") and isButton).performClick()
        compose.onNode(hasText("System default") and isSelectable()).performClick()

        assertEquals("", AppCompatDelegate.getApplicationLocales().toLanguageTags())
    }

    private val isTab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
    private val isButton = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
}
