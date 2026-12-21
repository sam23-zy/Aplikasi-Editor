package com.frameflow.studio.feature.templates

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class TemplatesScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private fun show() {
        compose.setContent { FrameflowTheme { TemplatesScreen() } }
    }

    private fun chip(label: String) = compose.onNode(hasText(label) and isSelectable())

    @Test
    fun everyCategoryIsOffered() {
        show()

        val categories = listOf(
            "Trending", "Cinematic", "Gaming", "Travel", "Social Media",
            "Business", "Photography", "Birthday", "Slideshow", "Intro & Outro",
        )
        for (category in categories) chip(category).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun trendingComesFirstAndTheLibrarySaysWhenItArrives() {
        show()

        chip("Trending").assertIsSelected()
        compose.onNodeWithText("Trending templates arrive in Phase 5").assertIsDisplayed()
        compose.onNodeWithText("The template library comes with Auto Edit", substring = true).assertIsDisplayed()
    }

    @Test
    fun choosingACategorySaysWhenItsTemplatesArrive() {
        show()

        chip("Cinematic").performClick()

        chip("Cinematic").assertIsSelected()
        chip("Trending").assertIsNotSelected()
        compose.onNodeWithText("Cinematic templates arrive in Phase 5").assertIsDisplayed()
    }

    @Test
    fun theChosenCategorySurvivesTheScreenBeingRecreated() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { FrameflowTheme { TemplatesScreen() } }

        chip("Gaming").performScrollTo().performClick()
        restoration.emulateSavedInstanceStateRestore()

        chip("Gaming").assertIsSelected()
        compose.onNodeWithText("Gaming templates arrive in Phase 5").assertIsDisplayed()
    }
}
