package com.frameflow.studio.feature.editor.art

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.art.Backdrop
import com.frameflow.studio.core.media.art.FrameArt
import com.frameflow.studio.core.media.art.StickerArt
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.ShapeKind
import com.frameflow.studio.feature.editor.EditorStatus
import com.frameflow.studio.feature.editor.EditorTool
import com.frameflow.studio.feature.editor.EditorTools
import com.frameflow.studio.feature.editor.EditorUiState
import com.frameflow.studio.feature.editor.RecordingActions
import com.frameflow.studio.feature.editor.ShapeChoice
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class ArtPanelsTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val calls = mutableListOf<String>()
    private var state by mutableStateOf(EditorUiState())

    private fun show(tool: EditorTool, shape: ShapeChoice = ShapeChoice(Backdrop.SNOW.topArgb, filled = true)) {
        state = EditorUiState(status = EditorStatus.READY, projectId = "p1", tool = tool, shape = shape, aspect = AspectRatio.Portrait9x16)
        compose.setContent {
            FrameflowTheme { EditorTools(state = state, actions = RecordingActions(calls)) }
        }
    }

    private fun text(id: Int): String = compose.activity.getString(id)

    private fun tagged(prefix: String): Int = compose
        .onAllNodes(SemanticsMatcher("tagged $prefix") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(prefix) == true })
        .fetchSemanticsNodes()
        .size

    @Test
    fun theStickerGridOffersThirty() {
        show(EditorTool.STICKERS)

        compose.onNodeWithText("Stickers").assertIsDisplayed()
        assertEquals(30, tagged("sticker_"))
        compose.onNodeWithContentDescription("Party hat").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Check mark").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Done").performClick()

        assertEquals(listOf("sticker:party-hat", "sticker:check", "tool:null"), calls)
    }

    @Test
    fun everyArtItemHasALabel() {
        // Within a panel no two are alike; a heart sticker and a heart shape may share a name.
        for (labels in listOf(StickerArt.entries.map { text(it.label) }, ShapeKind.entries.map { text(it.label) }, FrameArt.entries.map { text(it.label) })) {
            assertEquals(labels.size, labels.toSet().size, "no two alike: $labels")
            assertTrue(labels.none { it.isBlank() })
        }
        assertEquals(12, SHAPE_COLOURS.size)
        val colours = Backdrop.entries.map { text(it.label) }
        assertEquals(colours.size, colours.toSet().size, "every backdrop has its own name")
        assertEquals(
            listOf("Rectangle", "Rounded", "Circle", "Triangle", "Star", "Heart", "Line", "Arrow"),
            ShapeKind.entries.map { text(it.label) },
        )
        assertEquals(
            listOf("Instant photo", "Film strip", "Vignette", "Dotted", "Thirds grid", "Corner marks"),
            FrameArt.entries.map { text(it.label) },
        )

        show(EditorTool.STICKERS)
        for (sticker in StickerArt.entries) compose.onNodeWithContentDescription(text(sticker.label)).assertExists()
        state = state.copy(tool = EditorTool.SHAPES)
        for (kind in ShapeKind.entries) compose.onNodeWithContentDescription(text(kind.label)).assertExists()
        for (colour in SHAPE_COLOURS) compose.onNodeWithContentDescription(text(colour.label)).assertExists()
        state = state.copy(tool = EditorTool.FRAMES)
        for (frame in FrameArt.entries) compose.onNodeWithContentDescription(text(frame.label)).assertExists()
    }

    @Test
    fun theShapePanelShowsColoursAndStyles() {
        show(EditorTool.SHAPES, shape = ShapeChoice(Backdrop.CORAL.topArgb, filled = false))

        assertEquals(8, tagged("shape_"))
        assertEquals(12, tagged("swatch_"), "the twelve solid colours")
        compose.onNodeWithContentDescription("Coral").assertIsSelected()
        compose.onNodeWithContentDescription("Snow").assertIsNotSelected()
        compose.onNodeWithText("Outline").assertIsSelected()
        compose.onNodeWithText("Filled").assertIsNotSelected()

        compose.onNodeWithContentDescription("Cobalt").performScrollTo().performClick()
        compose.onNodeWithText("Filled").performClick()
        compose.onNodeWithContentDescription("Heart").performScrollTo().performClick()

        assertEquals(listOf("shapeColor:${Backdrop.COBALT.topArgb}", "shapeFilled:true", "shape:HEART"), calls)
    }

    @Test
    fun theFramePanelOffersSixAtTheCanvasShape() {
        show(EditorTool.FRAMES)

        compose.onNodeWithText("Frames").assertIsDisplayed()
        assertEquals(6, tagged("frame_"))
        val tall = compose.onNodeWithTag("frame_film").fetchSemanticsNode().size
        assertTrue(tall.height > tall.width, "a 9:16 canvas shows tall frames")

        state = state.copy(aspect = AspectRatio.Landscape16x9)
        compose.waitForIdle()
        val wide = compose.onNodeWithTag("frame_film").fetchSemanticsNode().size
        assertTrue(wide.width > wide.height, "a 16:9 canvas shows wide ones")

        compose.onNodeWithContentDescription("Thirds grid").performScrollTo().performClick()
        assertEquals(listOf("frame:thirds"), calls)
    }
}
