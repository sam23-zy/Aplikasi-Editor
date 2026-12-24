package com.frameflow.studio.feature.templates

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.TemplateCategory
import com.frameflow.studio.core.model.TextStyle
import java.io.File
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class TemplatesScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val selected = mutableListOf<TemplateChip>()
    private val opened = mutableListOf<String>()
    private val renamed = mutableListOf<Pair<String, String>>()
    private val deleted = mutableListOf<String>()

    private fun poster(id: String, name: String, mine: Boolean = false, lengthUs: Long = 15_000_000, slots: Int = 8, image: File? = null) =
        TemplatePoster(id, name, top = 0xFF3A2A55, bottom = 0xFF0E0E12, fontId = TextStyle.SANS, lengthUs = lengthUs, slots = slots, image = image, mine = mine)

    private fun show(posters: List<TemplatePoster>, mine: Boolean = false, chip: TemplateChip = if (mine) TemplateChip.Mine else TemplateChip.Of(TemplateCategory.TRENDING)) {
        val chips = (if (mine) listOf(TemplateChip.Mine) else emptyList()) + TemplateCategory.entries.map { TemplateChip.Of(it) }
        compose.setContent {
            FrameflowTheme {
                TemplatesContent(
                    state = TemplatesUiState(chips, chip, posters, faces = emptyMap()),
                    onSelect = { selected += it },
                    onOpen = { opened += it },
                    onRename = { id, name -> renamed += id to name },
                    onDelete = { deleted += it },
                )
            }
        }
    }

    private fun chip(label: String) = compose.onNode(hasText(label) and isSelectable())

    @Test
    fun everyCategoryIsOfferedAndMyTemplatesComesFirst() {
        show(listOf(poster("mine-1", "Our trip", mine = true)), mine = true)

        chip("My templates").assertIsSelected()
        val categories = listOf("Trending", "Cinematic", "Gaming", "Travel", "Social Media", "Business", "Photography", "Birthday", "Slideshow", "Intro & Outro")
        for (category in categories) chip(category).performScrollTo().assertIsDisplayed()
        chip("Gaming").performClick()
        assertEquals(listOf<TemplateChip>(TemplateChip.Of(TemplateCategory.GAMING)), selected)
    }

    @Test
    fun aPosterShowsItsLengthAndClips() {
        show(listOf(poster("beat-drop", "Beat Drop"), poster("loop-it", "Loop It", lengthUs = 5_600_000, slots = 1)))

        compose.onNodeWithText("Beat Drop").assertIsDisplayed()
        compose.onNodeWithText("15 s · 8 clips").assertIsDisplayed()
        compose.onNodeWithText("6 s · 1 clip").assertIsDisplayed()
    }

    @Test
    fun tappingAPosterOpensItsTemplate() {
        show(listOf(poster("level-up", "Level Up"), poster("pixel-rush", "Pixel Rush")))

        compose.onNodeWithText("Pixel Rush").performClick()

        assertEquals(listOf("pixel-rush"), opened)
    }

    @Test
    fun longPressOnASavedTemplateOffersRenameAndDelete() {
        show(listOf(poster("mine-1", "Our trip", mine = true)), mine = true)

        compose.onNodeWithTag("template_poster_mine-1").performTouchInput { longClick() }
        compose.onNodeWithText("Rename").assertIsDisplayed().performClick()
        compose.onNodeWithText("Rename template").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextReplacement("  Summer  ")
        compose.onNodeWithText("Save").performClick()

        compose.onNodeWithTag("template_poster_mine-1").performTouchInput { longClick() }
        compose.onNodeWithText("Delete").performClick()
        compose.onNodeWithText("Delete this template?").assertIsDisplayed()
        compose.onNodeWithText("Our trip will be removed. Projects made with it stay.").assertIsDisplayed()
        compose.onNodeWithText("Delete").performClick()

        assertEquals(listOf("mine-1" to "Summer"), renamed)
        assertEquals(listOf("mine-1"), deleted)
        assertEquals(emptyList(), opened)
    }

    @Test
    fun builtInPostersHaveNoMenu() {
        show(listOf(poster("level-up", "Level Up")))

        compose.onNodeWithTag("template_poster_level-up").performTouchInput { longClick() }

        compose.onNodeWithText("Rename").assertDoesNotExist()
        compose.onNodeWithText("Delete").assertDoesNotExist()
    }

    @Test
    fun aSavedTemplateShowsItsPicture() {
        show(listOf(poster("mine-1", "Our trip", mine = true, image = File("poster.jpg")), poster("mine-2", "Plain", mine = true)), mine = true)

        compose.onNodeWithTag("template_poster_image_mine-1", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("template_poster_image_mine-2", useUnmergedTree = true).assertDoesNotExist()
    }
}
