package com.frameflow.studio.feature.editor.overlay

import android.graphics.Bitmap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.LayerMask
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.MaskShape
import com.frameflow.studio.feature.editor.stage.StageStill
import com.frameflow.studio.feature.editor.text.TextStageOverlay
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class OverlayStageLayerTest {
    @get:Rule
    val compose = createComposeRule()

    private val started = mutableListOf<String>()
    private val moved = mutableListOf<Pair<String, LayerPlacement>>()
    private var taps = 0

    private fun still(placement: LayerPlacement = LayerPlacement(scale = 0.5f), shown: Boolean = false): StageStill {
        val picture = Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888)
        return StageStill(clipId = "o1", picture = picture, shownPicture = picture, placement = placement, shown = shown)
    }

    private fun show(still: StageStill, playing: Boolean = false) {
        compose.setContent {
            FrameflowTheme {
                Box(
                    Modifier
                        .size(320.dp, 180.dp)
                        .testTag("stage")
                        .clickable { taps++ },
                ) {
                    OverlayStageLayer(
                        still = still,
                        playing = playing,
                        onMoveStart = { started += it },
                        onMoved = { id, placement -> moved += id to placement },
                    )
                }
            }
        }
    }

    @Test
    fun dragMovesTheOverlayAndReportsOnRelease() {
        show(still())

        compose.onNodeWithTag("stage").performTouchInput {
            swipe(start = center, end = center + Offset(width * 0.25f, 0f), durationMillis = 300)
        }

        assertEquals(listOf("o1"), started)
        val (id, placement) = moved.single()
        assertEquals("o1", id)
        assertEquals(0.75f, placement.centerX, 0.002f)
        assertEquals(0.5f, placement.centerY, 0.002f)
        assertEquals(0.5f, placement.scale, 0.001f)
        assertEquals(0, taps, "a move is not a tap")
    }

    @Test
    fun theTitlesAboveLeaveTheOverlayItsGestures() {
        compose.setContent {
            FrameflowTheme {
                Box(
                    Modifier
                        .size(320.dp, 180.dp)
                        .testTag("stage")
                        .clickable { taps++ },
                ) {
                    OverlayStageLayer(
                        still = still(),
                        playing = false,
                        onMoveStart = { started += it },
                        onMoved = { id, placement -> moved += id to placement },
                    )
                    // As on the editor's stage: the titles' layer is drawn over the overlay's.
                    TextStageOverlay(stills = emptyList(), selectedId = "o1", playheadUs = 1_000_000, playing = false, onMoveStart = {}, onMoved = { _, _ -> })
                }
            }
        }

        compose.onNodeWithTag("stage").performTouchInput {
            swipe(start = center, end = center + Offset(width * 0.25f, 0f), durationMillis = 300)
        }

        assertEquals(listOf("o1"), started)
        assertEquals(0.75f, moved.single().second.centerX, 0.002f)
    }

    @Test
    fun tapIsLeftToTheStage() {
        show(still())

        compose.onNodeWithTag("stage").performTouchInput {
            down(center)
            up()
        }

        assertTrue(started.isEmpty() && moved.isEmpty())
        assertEquals(1, taps)
    }

    @Test
    fun noFrameWhilePlaying() {
        show(still(), playing = true)

        compose.onNodeWithTag("overlay_frame", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("stage").performTouchInput {
            swipe(start = center, end = center + Offset(width * 0.25f, 0f), durationMillis = 300)
        }
        assertTrue(moved.isEmpty(), "nothing moves while it plays")
    }

    @Test
    fun pausedOverlayIsFramed() {
        show(still())

        // The stage is clickable, so its parts are merged into it.
        compose.onNodeWithTag("overlay_frame", useUnmergedTree = true).assertExists()
    }

    private val picks = mutableListOf<Offset>()
    private val masks = mutableListOf<Pair<String, LayerMask>>()

    /** The overlay at half size, centred: its picture covers the middle half of the stage each way. */
    private fun showTool(picking: Boolean = false, mask: LayerMask? = null, masking: Boolean = false, playing: Boolean = false) {
        compose.setContent {
            FrameflowTheme {
                Box(
                    Modifier
                        .size(320.dp, 180.dp)
                        .testTag("stage")
                        .clickable { taps++ },
                ) {
                    OverlayStageLayer(
                        still = still(),
                        playing = playing,
                        onMoveStart = { started += it },
                        onMoved = { id, placement -> moved += id to placement },
                        picking = picking,
                        onPick = { u, v -> picks += Offset(u, v) },
                        mask = mask,
                        masking = masking,
                        onMaskMoved = { id, moved -> masks += id to moved },
                    )
                }
            }
        }
    }

    @Test
    fun pickingTapGivesThePicturePointUnderIt() {
        showTool(picking = true)

        compose.onNodeWithTag("stage").performTouchInput { click(Offset(width * 0.625f, height * 0.375f)) }

        val pick = picks.single()
        assertEquals(0.75f, pick.x, 0.01f)
        assertEquals(0.25f, pick.y, 0.01f)
        assertEquals(0, taps, "a pick is not the stage's tap")
    }

    @Test
    fun pickingTapOutsideTheOverlayPicksNothing() {
        showTool(picking = true)

        compose.onNodeWithTag("stage").performTouchInput { click(Offset(width * 0.1f, height * 0.5f)) }

        assertTrue(picks.isEmpty())
        assertEquals(0, taps, "nor does it play: the eyedropper is still out")
    }

    @Test
    fun whilePickingTheOverlayDoesNotMove() {
        showTool(picking = true)

        compose.onNodeWithTag("stage").performTouchInput {
            swipe(start = center, end = center + Offset(width * 0.25f, 0f), durationMillis = 300)
        }

        assertTrue(started.isEmpty() && moved.isEmpty())
    }

    @Test
    fun pickingWhilePlayingLeavesTheTapToTheStage() {
        showTool(picking = true, playing = true)

        compose.onNodeWithTag("stage").performTouchInput { click(center) }

        assertTrue(picks.isEmpty())
        assertEquals(1, taps)
    }

    @Test
    fun maskCentreFollowsTheDrag() {
        showTool(mask = LayerMask(MaskShape.CIRCLE), masking = true)
        compose.onNodeWithTag("overlay_mask", useUnmergedTree = true).assertExists()

        compose.onNodeWithTag("stage").performTouchInput {
            // Grabbed away from the centre: the centre moves as far as the finger, a quarter of the picture.
            swipe(start = Offset(width * 0.3f, height * 0.6f), end = Offset(width * 0.425f, height * 0.6f), durationMillis = 300)
        }

        val (id, moved) = masks.single()
        assertEquals("o1", id)
        assertEquals(0.75f, moved.centerX, 0.01f)
        assertEquals(0.5f, moved.centerY, 0.01f)
        assertEquals(LayerMask(MaskShape.CIRCLE).copy(centerX = moved.centerX, centerY = moved.centerY), moved, "only the centre moves")
        assertTrue(started.isEmpty() && this.moved.isEmpty(), "the overlay stays where it is")
        assertEquals(0, taps)
    }

    @Test
    fun maskCentreStaysOnThePicture() {
        showTool(mask = LayerMask(MaskShape.RECTANGLE, centerX = 0.8f), masking = true)

        compose.onNodeWithTag("stage").performTouchInput {
            swipe(start = center, end = Offset(width * 0.95f, height * 0.05f), durationMillis = 300)
        }

        val moved = masks.single().second
        assertEquals(1f, moved.centerX)
        assertEquals(0f, moved.centerY)
    }

    @Test
    fun maskTapIsLeftToTheStage() {
        showTool(mask = LayerMask(MaskShape.LINEAR), masking = true)

        compose.onNodeWithTag("stage").performTouchInput { click(center) }

        assertTrue(masks.isEmpty())
        assertEquals(1, taps)
    }

    @Test
    fun withoutAMaskTheMaskPanelMovesNothing() {
        showTool(mask = null, masking = true)
        compose.onNodeWithTag("overlay_mask", useUnmergedTree = true).assertDoesNotExist()

        compose.onNodeWithTag("stage").performTouchInput {
            swipe(start = center, end = center + Offset(width * 0.25f, 0f), durationMillis = 300)
        }

        assertTrue(masks.isEmpty() && moved.isEmpty() && started.isEmpty())
    }

    @Test
    fun noOutlineWithoutTheMaskPanel() {
        showTool(mask = LayerMask(MaskShape.CIRCLE), masking = false)

        compose.onNodeWithTag("overlay_mask", useUnmergedTree = true).assertDoesNotExist()
        assertNull(masks.firstOrNull())
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun talkBackMovesTheMaskCentreInSteps() {
        showTool(mask = LayerMask(MaskShape.CIRCLE, centerX = 0.98f), masking = true)
        val mask = compose.onNodeWithContentDescription("Mask", useUnmergedTree = true)

        mask.performCustomAccessibilityActionWithLabel("Move right")
        mask.performCustomAccessibilityActionWithLabel("Move up")

        val centres = masks.map { (_, moved) -> Offset(moved.centerX, moved.centerY) }
        assertEquals(2, centres.size)
        assertEquals(1f, centres[0].x, 0.0001f, "held to the picture")
        assertEquals(0.5f, centres[0].y, 0.0001f)
        assertEquals(0.98f, centres[1].x, 0.0001f)
        assertEquals(0.45f, centres[1].y, 0.0001f)
    }
}
