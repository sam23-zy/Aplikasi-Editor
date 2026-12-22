package com.frameflow.studio.feature.editor.crop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.CropRect
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.feature.editor.ClipUi
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class CropEditorTest {

    @get:Rule
    val compose = createComposeRule()

    private val applied = mutableListOf<ClipTransform>()
    private var closes = 0
    private val wide = 16f / 9f

    private fun video(transform: ClipTransform = ClipTransform()) = ClipUi(
        clip = Clip("c1", "a1", startUs = 0, sourceStartUs = 0, sourceEndUs = 10_000_000, transform = transform),
        asset = MediaAsset(
            id = "a1",
            uri = "content://media/external/video/media/1",
            kind = MediaKind.VIDEO,
            displayName = "VID_1.mp4",
            durationUs = 10_000_000,
            width = 1920,
            height = 1080,
            hasAudio = true,
        ),
        offline = false,
    )

    private fun show(clip: ClipUi) {
        compose.setContent {
            FrameflowTheme {
                CropEditor(
                    clip = clip,
                    playheadUs = 2_000_000,
                    onApply = { applied += it },
                    onClose = { closes++ },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }

    private fun done() = compose.onNodeWithContentDescription("Done").performClick()

    private fun assertNear(expected: CropRect, actual: CropRect, tolerance: Float = 1e-4f) {
        val pairs = listOf(
            expected.left to actual.left,
            expected.top to actual.top,
            expected.right to actual.right,
            expected.bottom to actual.bottom,
        )
        assertTrue(pairs.all { (e, a) -> abs(e - a) < tolerance }, "Expected $expected, was $actual")
    }

    @Test
    fun resetRestoresTheFullFrame() {
        show(video(ClipTransform(rotationDegrees = 90, flipHorizontal = true, crop = CropRect(0.1f, 0.1f, 0.9f, 0.9f))))

        compose.onNodeWithText("Reset").assertIsEnabled().performClick()
        compose.onNodeWithText("Reset").assertIsNotEnabled()
        done()

        assertEquals(listOf(ClipTransform()), applied)
        assertEquals(1, closes)
    }

    @Test
    fun rotateTurnsClockwise() {
        show(video())

        compose.onNodeWithText("Rotate").performClick()
        done()

        assertEquals(listOf(ClipTransform(rotationDegrees = 90)), applied)
    }

    @Test
    fun aFullTurnChangesNothing_soDoneOnlyCloses() {
        show(video())

        repeat(4) { compose.onNodeWithText("Rotate").performClick() }
        compose.onNodeWithText("Reset").assertIsNotEnabled()
        done()

        assertEquals(emptyList(), applied)
        assertEquals(1, closes)
    }

    @Test
    fun aspectPresetCentresACrop() {
        show(video())
        compose.onNodeWithText("Free").assertIsSelected()

        compose.onNodeWithText("1:1").performClick()

        compose.onNodeWithText("1:1").assertIsSelected()
        compose.onNodeWithText("Free").assertIsNotSelected()
        done()
        assertNear(CropRect(7f / 32, 0f, 25f / 32, 1f), applied.single().crop)
    }

    @Test
    fun doneCommitsOnce() {
        show(video())

        compose.onNodeWithText("Rotate").performClick()
        compose.onNodeWithText("Flip horizontal").performClick()
        compose.onNodeWithText("Flip vertical").performClick()
        compose.onNodeWithText("4:5").performClick()
        done()

        val expected = ClipTransform()
            .rotatedClockwise()
            .flippedHorizontally()
            .flippedVertically()
            .withAspect(CropAspect.R4x5, wide)
        assertEquals(listOf(expected), applied)
        assertEquals(1, closes)
    }

    @Test
    fun draggingACornerCrops() {
        show(video())

        compose.onNodeWithTag("crop_box").performTouchInput {
            swipe(start = bottomRight - Offset(1f, 1f), end = center, durationMillis = 300)
        }
        done()

        val crop = applied.single().crop
        assertEquals(0f, crop.left)
        assertEquals(0f, crop.top)
        assertNear(CropRect(0f, 0f, 0.5f, 0.5f), crop, tolerance = 0.02f)
    }

    @Test
    fun draggingInsideMovesTheBox_andItStopsAtTheEdge() {
        show(video())
        compose.onNodeWithText("1:1").performClick()

        compose.onNodeWithTag("crop_box").performTouchInput {
            swipe(start = center, end = center + Offset(width.toFloat(), 0f), durationMillis = 300)
        }
        done()

        assertNear(CropRect(7f / 16, 0f, 1f, 1f), applied.single().crop)
    }
}
