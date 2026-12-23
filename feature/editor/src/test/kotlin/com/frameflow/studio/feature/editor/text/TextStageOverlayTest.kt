package com.frameflow.studio.feature.editor.text

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.Keyframe
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.TextClip
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class TextStageOverlayTest {
    @get:Rule
    val compose = createComposeRule()

    private val started = mutableListOf<String>()
    private val moved = mutableListOf<Pair<String, LayerPlacement>>()

    private fun still(placement: LayerPlacement = LayerPlacement()) = StillText(
        text = TextClip("t1", 0, 3_000_000, "Hi", placement = placement),
        bitmap = Bitmap.createBitmap(100, 40, Bitmap.Config.ARGB_8888),
        renderScale = placement.scale,
        frameWidth = 720,
        shown = true,
    )

    private fun show(still: StillText) {
        compose.setContent {
            FrameflowTheme {
                Box(
                    Modifier
                        .size(300.dp, 400.dp)
                        .testTag("stage"),
                ) {
                    TextStageOverlay(
                        stills = listOf(still),
                        selectedId = "t1",
                        playheadUs = 1_000_000,
                        playing = false,
                        onMoveStart = { started += it },
                        onMoved = { id, placement -> moved += id to placement },
                    )
                }
            }
        }
    }

    @Test
    fun dragMovesTheCentreByTheFrameFraction() {
        show(still())

        compose.onNodeWithTag("stage").performTouchInput {
            swipe(start = center, end = center + Offset(width * 0.2f, -height * 0.1f), durationMillis = 300)
        }

        assertEquals(listOf("t1"), started)
        val (id, placement) = moved.single()
        assertEquals("t1", id)
        assertEquals(0.7f, placement.centerX, 0.002f)
        assertEquals(0.4f, placement.centerY, 0.002f)
        assertEquals(1f, placement.scale, 0.001f)
    }

    @Test
    fun dragStartsFromTheTitlesPlacementAtThePlayhead() {
        // Its keyframes hold it at the left third until 2 s; its own placement is the centre.
        val keyframed = TextClip(
            "t1",
            0,
            3_000_000,
            "Hi",
            keyframes = listOf(Keyframe(0, LayerPlacement(centerX = 0.3f)), Keyframe(2_000_000, LayerPlacement(centerX = 0.3f))),
        )
        show(still().copy(text = keyframed))

        compose.onNodeWithTag("stage").performTouchInput {
            swipe(start = center, end = center + Offset(width * 0.2f, 0f), durationMillis = 300)
        }

        assertEquals(0.5f, moved.single().second.centerX, 0.002f)
    }

    @Test
    fun pinchScales() {
        show(still(LayerPlacement(scale = 1.5f)))

        compose.onNodeWithTag("stage").performTouchInput {
            pinch(
                start0 = center - Offset(40f, 0f),
                end0 = center - Offset(80f, 0f),
                start1 = center + Offset(40f, 0f),
                end1 = center + Offset(80f, 0f),
                durationMillis = 300,
            )
        }

        assertEquals(3f, moved.single().second.scale, 0.05f)
    }

    @Test
    fun twoFingerTurnRotates() {
        show(still(LayerPlacement(rotationDegrees = 10f)))

        compose.onNodeWithTag("stage").performTouchInput {
            down(0, center + Offset(-60f, 0f))
            down(1, center + Offset(60f, 0f))
            for (step in 1..9) {
                val angle = step * 10.0 * PI / 180
                val reach = Offset((60 * cos(angle)).toFloat(), (60 * sin(angle)).toFloat())
                updatePointerTo(0, center - reach)
                updatePointerTo(1, center + reach)
                move()
            }
            up(0)
            up(1)
        }

        assertEquals(100f, moved.single().second.rotationDegrees, 1f)
    }

    @Test
    fun aTapLeavesItWhereItIs() {
        show(still())

        compose.onNodeWithTag("stage").performTouchInput {
            down(center)
            up()
        }

        assertTrue(started.isEmpty() && moved.isEmpty())
    }
}
