package com.frameflow.studio

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class, qualifiers = "w400dp-h860dp")
class NavigationTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun everyTabOpensItsScreen() {
        val tabs = listOf(
            "Projects" to "Projects",
            "AI Studio" to "AI Studio",
            "Templates" to "Templates",
            "Settings" to "Settings",
            "Home" to "FRAMEFLOW",
        )
        for ((tab, title) in tabs) {
            compose.onNode(hasText(tab) and isTab).performClick()
            compose.onNode(hasText(title) and isHeading()).assertIsDisplayed()
        }
    }

    @Test
    fun backFromProjectsReturnsHome() {
        compose.onNode(hasText("Projects") and isTab).performClick()
        compose.onNode(hasText("Projects") and isHeading()).assertIsDisplayed()

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }

        compose.onNode(hasText("FRAMEFLOW") and isHeading()).assertIsDisplayed()
    }

    private val isTab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
}
