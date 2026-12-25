package com.frameflow.studio.feature.editor.photo

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.CutoutBackground
import com.frameflow.studio.core.model.OwnedMedia
import com.frameflow.studio.core.model.PhotoCutout
import com.frameflow.studio.feature.editor.CutoutUi
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class CutoutPanelTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()
    private val mask = OwnedMedia.projectUri("cutout-mask1.png")
    private var shown by mutableStateOf(CutoutUi(PhotoCutout(OwnedMedia.projectUri("cutout-mask1.png")), backgroundName = null))

    private fun show(cutout: CutoutUi) {
        shown = cutout
        compose.setContent {
            FrameflowTheme {
                CutoutPanel(
                    cutout = shown,
                    onBackground = { background ->
                        calls += "background:$background"
                        shown = shown.copy(cutout = shown.cutout.copy(background = background))
                    },
                    onPickPhoto = { calls += "pickPhoto" },
                    onPreviewEdge = { feather, edge -> calls += "previewEdge:$feather,$edge" },
                    onCommitEdge = { feather, edge -> calls += "commitEdge:$feather,$edge" },
                    onPreviewBlur = { amount -> calls += "previewBlur:$amount" },
                    onFindAgain = { calls += "findAgain" },
                    onRemove = { calls += "remove" },
                    onDone = { calls += "done" },
                )
            }
        }
    }

    @Test
    fun fourBackgroundsAndTheSwatches() {
        show(CutoutUi(PhotoCutout(mask), backgroundName = null))
        for (name in listOf("None", "Colour", "Blur", "Photo")) compose.onNodeWithText(name).assertExists()
        compose.onNodeWithText("None").assertIsSelected()
        compose.onAllNodesWithContentDescription("White").assertCountEquals(0)

        compose.onNodeWithText("Colour").performClick()

        assertEquals(listOf("background:${CutoutBackground.Colour(0xFFFFFFFF)}"), calls, "white is the first swatch")
        compose.onNodeWithText("Colour").assertIsSelected()
        for (name in listOf("White", "Black", "Grey", "Cream", "Sky blue", "Mint", "Rose", "Sand")) {
            compose.onNodeWithContentDescription(name).assertExists()
        }
        compose.onNodeWithContentDescription("White").assertIsSelected()

        compose.onNodeWithContentDescription("Mint").performClick()

        assertEquals("background:${CutoutBackground.Colour(0xFFCDEBD9)}", calls.last())
        compose.onNodeWithContentDescription("Mint").assertIsSelected()
    }

    @Test
    fun blurShowsItsAmount() {
        show(CutoutUi(PhotoCutout(mask), backgroundName = null))
        compose.onAllNodesWithText("Amount").assertCountEquals(0)

        compose.onNodeWithText("Blur").performClick()

        assertEquals(listOf("background:${CutoutBackground.Blur(0.5f)}"), calls)
        compose.onNodeWithText("Amount").assertExists()
        compose.onNodeWithText("50%").assertExists()

        compose.onNodeWithContentDescription("Amount").performTouchInput { swipeRight(startX = left + width * 0.5f, endX = right) }

        assertTrue(calls.any { it.startsWith("previewBlur:") }, "the blur is tried as it slides: $calls")
        val committed = calls.last()
        assertTrue(committed.startsWith("background:Blur(amount=") && committed != "background:${CutoutBackground.Blur(0.5f)}", committed)
    }

    @Test
    fun photoOpensTheGallery() {
        show(CutoutUi(PhotoCutout(mask), backgroundName = null))

        compose.onNodeWithText("Photo").performClick()

        assertEquals(listOf("pickPhoto"), calls, "the gallery picks it; nothing changes until then")
        compose.onNodeWithText("None").assertIsSelected()

        shown = CutoutUi(PhotoCutout(mask, CutoutBackground.Photo("a2")), backgroundName = "Beach.jpg")
        compose.onNodeWithText("Photo").assertIsSelected()
        compose.onNodeWithText("Beach.jpg").assertExists()
        compose.onNodeWithText("Change").performClick()
        assertEquals(listOf("pickPhoto", "pickPhoto"), calls)
    }

    @Test
    fun findAgainAndRemoveAreThere() {
        show(CutoutUi(PhotoCutout(mask), backgroundName = null))
        compose.onNodeWithText("Feather").assertExists()
        compose.onNodeWithText("30%").assertExists()
        compose.onNodeWithText("Edge").assertExists()

        compose.onNodeWithContentDescription("Feather").performTouchInput { swipeRight(startX = left + width * 0.3f, endX = right) }

        assertTrue(calls.any { it.startsWith("previewEdge:") }, "the edge is tried as it slides: $calls")
        assertEquals(1, calls.count { it.startsWith("commitEdge:") }, "one step on release: $calls")
        val (feather, edge) = calls.last().removePrefix("commitEdge:").split(",").map(String::toFloat)
        assertTrue(feather > 0.9f, "Feather slid to the end: $feather")
        assertEquals(0f, edge, "Edge stays where it was")

        compose.onNodeWithText("Find again").performClick()
        compose.onNodeWithText("Remove cut-out").performClick()
        compose.onAllNodesWithText("Find again").assertCountEquals(1)

        assertEquals(listOf("findAgain", "remove"), calls.takeLast(2))
    }
}
