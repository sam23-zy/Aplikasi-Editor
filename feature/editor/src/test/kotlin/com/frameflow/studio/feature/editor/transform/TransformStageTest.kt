package com.frameflow.studio.feature.editor.transform

import android.graphics.Bitmap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.feature.editor.stage.StageStill
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class TransformStageTest {
    @get:Rule
    val compose = createComposeRule()

    private val started = mutableListOf<String>()
    private val moved = mutableListOf<Pair<String, LayerPlacement>>()
    private var taps = 0

    private fun still(placement: LayerPlacement = LayerPlacement()): StageStill {
        val picture = Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888)
        return StageStill(clipId = "c1", picture = picture, shownPicture = picture, placement = placement, shown = false)
    }

    private fun show(still: StageStill?, playing: Boolean = false) {
        compose.setContent {
            FrameflowTheme {
                Box(
                    Modifier
                        .size(320.dp, 180.dp)
                        .testTag("stage")
                        .clickable { taps++ },
                ) {
                    TransformStage(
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
    fun dragPansTheClipFromWhereItIs() {
        show(still(LayerPlacement(scale = 2f)))

        compose.onNodeWithTag("stage").performTouchInput {
            swipe(start = center, end = center + Offset(-width * 0.1f, height * 0.2f), durationMillis = 300)
        }

        assertEquals(listOf("c1"), started)
        val (id, placement) = moved.single()
        assertEquals("c1", id)
        assertEquals(0.4f, placement.centerX, 0.002f)
        assertEquals(0.7f, placement.centerY, 0.002f)
        assertEquals(2f, placement.scale, 0.001f)
        assertEquals(0, taps)
    }

    @Test
    fun theMainClipHasNoFrame() {
        show(still())

        compose.onNodeWithTag("transform_stage", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("transform_frame", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun withoutItsStillTouchesReachTheStage() {
        show(still = null)

        compose.onNodeWithTag("stage").performClick()
        assertEquals(1, taps)

        compose.onNodeWithTag("stage").performTouchInput {
            swipe(start = center, end = center + Offset(width * 0.25f, 0f), durationMillis = 300)
        }
        assertTrue(started.isEmpty())
        assertTrue(moved.isEmpty())
    }

    @Test
    fun whilePlayingNothingMoves() {
        show(still(), playing = true)

        compose.onNodeWithTag("stage").performTouchInput {
            swipe(start = center, end = center + Offset(width * 0.25f, 0f), durationMillis = 300)
        }

        assertTrue(started.isEmpty())
        assertTrue(moved.isEmpty())
    }
}
