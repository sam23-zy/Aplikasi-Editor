package com.frameflow.studio.feature.editor.overlay

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.LayerMask
import com.frameflow.studio.core.model.MaskShape
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class MaskPanelTest {
    @get:Rule
    val compose = createComposeRule()

    private val masks = mutableListOf<LayerMask?>()
    private var current by mutableStateOf<LayerMask?>(null)

    private fun show(mask: LayerMask?) {
        current = mask
        compose.setContent {
            FrameflowTheme {
                MaskPanel(mask = current, onMask = { masks += it }, onDone = {})
            }
        }
    }

    @Test
    fun choosingAShapeSetsItsDefaultsAndKeepsTheCentre() {
        show(LayerMask(MaskShape.CIRCLE, centerX = 0.3f, centerY = 0.6f, width = 0.8f, feather = 0.2f, invert = true))
        compose.onNodeWithText("Circle").assertIsSelected()

        compose.onNodeWithText("Rectangle").performClick()

        assertEquals(listOf<LayerMask?>(LayerMask(MaskShape.RECTANGLE, centerX = 0.3f, centerY = 0.6f)), masks)
    }

    @Test
    fun aFirstShapeStartsInTheMiddle() {
        show(mask = null)
        compose.onNodeWithText("None").assertIsSelected()
        compose.onNodeWithContentDescription("Feather").assertDoesNotExist()

        compose.onNodeWithText("Linear").performClick()

        assertEquals(listOf<LayerMask?>(LayerMask(MaskShape.LINEAR)), masks)
    }

    @Test
    fun noneRemovesTheMask() {
        show(LayerMask(MaskShape.MIRROR))

        compose.onNodeWithText("None").performClick()

        assertEquals(listOf<LayerMask?>(null), masks)
    }

    @Test
    fun roundnessOnlyForRectangle() {
        show(LayerMask(MaskShape.CIRCLE))
        compose.onNodeWithContentDescription("Roundness").assertDoesNotExist()

        current = LayerMask(MaskShape.RECTANGLE)

        compose.onNodeWithContentDescription("Roundness").assertExists()
    }

    @Test
    fun sizeSlidersFollowTheShape() {
        show(LayerMask(MaskShape.LINEAR))
        compose.onNodeWithContentDescription("Width").assertDoesNotExist()
        compose.onNodeWithContentDescription("Band").assertDoesNotExist()

        current = LayerMask(MaskShape.MIRROR)
        compose.onNodeWithContentDescription("Band").assertExists()
        compose.onNodeWithContentDescription("Width").assertDoesNotExist()

        current = LayerMask(MaskShape.CIRCLE)
        compose.onNodeWithContentDescription("Width").assertExists()
        compose.onNodeWithContentDescription("Height").assertExists()
        compose.onNodeWithContentDescription("Band").assertDoesNotExist()
    }

    @Test
    fun slidersCommitTheirValues() {
        show(LayerMask(MaskShape.RECTANGLE))

        compose.onNodeWithContentDescription("Rotation").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(-45f) }
        compose.onNodeWithContentDescription("Band").assertDoesNotExist()
        compose.onNodeWithContentDescription("Height").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(150f) }

        assertEquals(
            listOf<LayerMask?>(LayerMask(MaskShape.RECTANGLE, rotationDegrees = -45f), LayerMask(MaskShape.RECTANGLE, height = 1.5f)),
            masks,
        )
    }

    @Test
    fun invertToggles() {
        show(LayerMask(MaskShape.LINEAR))

        compose.onNodeWithText("Invert").performScrollTo().assertIsOff().performClick()

        assertEquals(listOf<LayerMask?>(LayerMask(MaskShape.LINEAR, invert = true)), masks)
    }
}
