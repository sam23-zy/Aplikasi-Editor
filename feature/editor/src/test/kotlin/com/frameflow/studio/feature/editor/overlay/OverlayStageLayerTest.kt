package com.frameflow.studio.feature.editor.overlay

import android.graphics.Bitmap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.feature.editor.stage.StageStill
import com.frameflow.studio.feature.editor.text.TextStageOverlay
import kotlin.test.assertEquals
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
}
