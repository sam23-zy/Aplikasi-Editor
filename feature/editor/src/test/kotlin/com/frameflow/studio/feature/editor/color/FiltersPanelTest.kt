package com.frameflow.studio.feature.editor.color

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.data.looks.SavedLut
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.color.BuiltInLooks
import com.frameflow.studio.core.model.Adjustments
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.ColorPreset
import com.frameflow.studio.core.model.FilterChoice
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
// Wide enough for every look to be on show, so their order can be read.
@Config(qualifiers = "w1400dp-h860dp")
class FiltersPanelTest {
    @get:Rule
    val compose = createComposeRule()

    private val lut = SavedLut("l1", "Teal night", addedAtMillis = 1)
    private val preset = ColorPreset(
        "p1",
        "Mine",
        ColorGrade(adjustments = Adjustments(contrast = 0.3f), filter = FilterChoice.builtin("film", 0.5f)),
        savedAtMillis = 2,
    )
    private val calls = mutableListOf<String>()
    private val previews = mutableListOf<ColorGrade>()
    private val commits = mutableListOf<ColorGrade>()
    private var state by mutableStateOf(ui())

    private fun ui(grade: ColorGrade = ColorGrade(), missing: Boolean = false) =
        FiltersUi(grade = grade, thumbnails = emptyMap(), luts = listOf(lut), presets = listOf(preset), missingLook = missing)

    private fun show(start: FiltersUi = ui()) {
        state = start
        compose.setContent {
            FrameflowTheme {
                FiltersPanel(
                    state = state,
                    onPreview = { previews += it },
                    onCommit = {
                        commits += it
                        state = state.copy(grade = it)
                    },
                    onImport = { calls += "import" },
                    onSavePreset = { calls += "save:$it" },
                    onRenameLut = { id, name -> calls += "renameLut:$id:$name" },
                    onDeleteLut = { calls += "deleteLut:$it" },
                    onRenamePreset = { id, name -> calls += "renamePreset:$id:$name" },
                    onDeletePreset = { calls += "deletePreset:$it" },
                    onClose = { calls += "close" },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }

    /** The looks on show, in order, by the key in their `look_<key>` tag. */
    private fun looks(): List<String> = compose
        .onAllNodes(SemanticsMatcher("has a look tag") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("look_") == true })
        .fetchSemanticsNodes()
        .map { it.config[SemanticsProperties.TestTag].removePrefix("look_") }

    private fun range(current: Float) = SemanticsMatcher("at $current") {
        it.config[SemanticsProperties.ProgressBarRangeInfo].current == current
    }

    @Test
    fun noneComesFirstThenPresetsLutsAndLooks() {
        show()
        assertEquals(
            listOf("none", "preset:p1", "lut:l1") + BuiltInLooks.names.map { "builtin:$it" },
            looks(),
        )
        compose.onNodeWithTag("look_none").assertIsSelected()
    }

    @Test
    fun tappingALookAppliesItAtFull_andShowsIntensity() {
        show()
        compose.onNodeWithContentDescription("Intensity").assertDoesNotExist()

        compose.onNodeWithText("Vivid").performClick()

        assertEquals(listOf(ColorGrade(filter = FilterChoice.builtin("vivid", 1f))), commits)
        compose.onNodeWithTag("look_builtin:vivid").assertIsSelected()
        compose.onNodeWithContentDescription("Intensity").assertIsDisplayed().assert(range(1f))
    }

    @Test
    fun intensityCommitsOnRelease() {
        val vivid = ColorGrade(adjustments = Adjustments(exposure = 0.2f), filter = FilterChoice.builtin("vivid", 1f))
        show(ui(vivid))

        compose.onNodeWithContentDescription("Intensity").performTouchInput { swipeRight(startX = centerX - width * 0.2f, endX = centerX) }

        assertTrue(previews.isNotEmpty())
        assertEquals(1, commits.size, "$commits")
        val intensity = commits.single().filter!!.intensity
        assertTrue(intensity in 0.3f..0.7f, "$intensity")
        assertEquals(vivid.adjustments, commits.single().adjustments)

        compose.onNodeWithContentDescription("Intensity").performSemanticsAction(SemanticsActions.SetProgress) { it(0.25f) }
        assertEquals(FilterChoice.builtin("vivid", 0.25f), commits.last().filter)
    }

    @Test
    fun presetAppliesItsWholeGrade() {
        show(ui(ColorGrade(adjustments = Adjustments(exposure = 0.4f))))
        compose.onNodeWithText("Mine").performClick()
        assertEquals(listOf(preset.grade), commits)
        compose.onNodeWithTag("look_preset:p1").assertIsSelected()
    }

    @Test
    fun longPressOffersRenameAndDelete() {
        show()
        compose.onNodeWithTag("look_lut:l1").performTouchInput { longClick() }
        compose.onNodeWithText("Rename").performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("Teal")
        compose.onNodeWithText("Save").performClick()

        compose.onNodeWithTag("look_preset:p1").performTouchInput { longClick() }
        compose.onNodeWithText("Delete").performClick()
        compose.onNodeWithText("Delete").performClick()

        assertEquals(listOf("renameLut:l1:Teal", "deletePreset:p1"), calls)

        // Built-in looks are not the user's to rename.
        compose.onNodeWithTag("look_builtin:vivid").performTouchInput { longClick() }
        compose.onNodeWithText("Rename").assertDoesNotExist()
    }

    @Test
    fun missingLookIsNamedAndCanBeRemoved() {
        val gone = ColorGrade(adjustments = Adjustments(contrast = 0.2f), filter = FilterChoice.lut("gone", 0.8f))
        show(ui(gone, missing = true))

        compose.onNodeWithText("This project's look isn't on this device, so it shows without it.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Intensity").assertDoesNotExist()
        compose.onNodeWithText("Remove").performClick()

        assertEquals(listOf(gone.copy(filter = null)), commits)
    }

    @Test
    fun importLutAndSavePreset() {
        show()
        compose.onNodeWithText("Save preset").assertIsNotEnabled()
        compose.onNodeWithText("Import LUT").performClick()

        state = ui(ColorGrade(adjustments = Adjustments(saturation = 0.3f)))
        compose.onNodeWithText("Save preset").assertIsEnabled().performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("Warm skin")
        compose.onNodeWithText("Save").performClick()

        assertEquals(listOf("import", "save:Warm skin"), calls)
    }
}
