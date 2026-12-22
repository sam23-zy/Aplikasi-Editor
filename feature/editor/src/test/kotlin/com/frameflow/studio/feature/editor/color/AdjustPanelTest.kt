package com.frameflow.studio.feature.editor.color

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.Adjustments
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.CurvePoint
import com.frameflow.studio.core.model.FilterChoice
import com.frameflow.studio.core.model.HslBand
import com.frameflow.studio.core.model.HslShift
import com.frameflow.studio.core.model.ToneCurves
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class AdjustPanelTest {
    @get:Rule
    val compose = createComposeRule()

    private val previews = mutableListOf<ColorGrade>()
    private val commits = mutableListOf<ColorGrade>()
    private var closes = 0
    private var grade by mutableStateOf(ColorGrade())

    private fun show(start: ColorGrade = ColorGrade()) {
        grade = start
        compose.setContent {
            FrameflowTheme {
                AdjustPanel(
                    grade = grade,
                    onPreview = { previews += it },
                    onCommit = {
                        commits += it
                        grade = it
                    },
                    onClose = { closes++ },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }

    private fun choose(label: String) = compose.onNodeWithText(label).performScrollTo().performClick()

    private fun range(from: Float, to: Float, current: Float) = SemanticsMatcher("range $from..$to at $current") {
        val info = it.config[SemanticsProperties.ProgressBarRangeInfo]
        info.range.start == from && info.range.endInclusive == to && info.current == current
    }

    @Test
    fun choosingExposureShowsItsSliderAtZero() {
        show()
        choose("Contrast")
        choose("Exposure")

        compose.onNodeWithContentDescription("Exposure").assert(range(-1f, 1f, 0f))
        compose.onNodeWithText("0").assertIsDisplayed()
    }

    @Test
    fun draggingPreviewsThenCommitsOnce() {
        show()
        choose("Contrast")

        compose.onNodeWithContentDescription("Contrast").performTouchInput { swipeRight(startX = centerX, endX = right) }

        assertTrue(previews.isNotEmpty(), "the drag previews")
        assertEquals(1, commits.size, "the release commits once")
        assertEquals(previews.last(), commits.single())
        assertTrue(commits.single().adjustments.contrast > 0.5f)
        assertEquals(0, closes)
    }

    @Test
    fun resetAndResetAll() {
        val look = FilterChoice.builtin("mono")
        show(ColorGrade(adjustments = Adjustments(exposure = 0.4f, contrast = 0.2f), filter = look))
        choose("Exposure")
        compose.onNodeWithText("+40").assertIsDisplayed()

        compose.onNodeWithText("Reset").performClick()
        assertEquals(ColorGrade(adjustments = Adjustments(contrast = 0.2f), filter = look), commits.last())
        compose.onNodeWithText("Reset").assertIsNotEnabled()

        compose.onNodeWithText("Reset all").performClick()
        assertEquals(ColorGrade(filter = look), commits.last(), "Reset all leaves the look to the Filters panel")
        compose.onNodeWithText("Reset all").assertIsNotEnabled()
    }

    @Test
    fun hslBlueSaturationLandsOnTheBlueBand() {
        show()
        choose("HSL")

        compose.onNodeWithContentDescription("Blue").performClick()
        compose.onNodeWithContentDescription("Saturation").performSemanticsAction(SemanticsActions.SetProgress) { it(0.5f) }

        assertEquals(mapOf(HslBand.BLUE to HslShift(saturation = 0.5f)), commits.last().hsl)
        compose.onNodeWithText("+50").assertIsDisplayed()
    }

    @Test
    fun curvesChannelChipsSwitchTheCurve() {
        show()
        choose("Curves")

        compose.onNodeWithText("Red").performClick()
        compose.onNodeWithTag("curves_editor").performTouchInput { click(center) }

        val curves = commits.last().curves
        assertEquals(ToneCurves.Straight, curves.master)
        assertEquals(3, curves.red.size)
        val added = curves.red[1]
        assertEquals(0.5f, added.x, 0.02f)
        assertEquals(0.5f, added.y, 0.02f)

        compose.onNodeWithText("RGB").performClick()
        compose.onNodeWithTag("curves_editor").performTouchInput { click(percentOffset(0.25f, 0.5f)) }
        assertEquals(3, commits.last().curves.master.size)
        assertEquals(curves.red, commits.last().curves.red, "the red curve stays")
        assertEquals(CurvePoint(0f, 0f), commits.last().curves.master.first())
    }

    @Test
    fun sharpnessRunsFromZero() {
        show()
        choose("Sharpness")

        compose.onNodeWithContentDescription("Sharpness").assert(range(0f, 1f, 0f))
        compose.onNodeWithContentDescription("Sharpness").performSemanticsAction(SemanticsActions.SetProgress) { it(0.45f) }

        assertEquals(0.45f, commits.last().adjustments.sharpness, 1e-4f)
        compose.onNodeWithText("45").assertIsDisplayed()
    }
}
