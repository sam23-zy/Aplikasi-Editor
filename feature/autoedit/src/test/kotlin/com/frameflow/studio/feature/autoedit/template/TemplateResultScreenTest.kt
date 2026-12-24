package com.frameflow.studio.feature.autoedit.template

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.autoedit.plan.MusicChoice
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.feature.autoedit.AutoEditStage
import com.frameflow.studio.feature.autoedit.MusicStatus
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class TemplateResultScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()

    private val actions = TemplateResultActions(
        onBack = { calls += "back" },
        setScale = { calls += "scale $it" },
        setText = { index, text -> calls += "text $index $text" },
        setMusic = { calls += "music $it" },
        pickFromPhone = { calls += "phone" },
        replaceSlot = { calls += "replace $it" },
        togglePlay = { calls += "play" },
        seekTo = { calls += "seek $it" },
        edit = { calls += "edit $it" },
        export = { calls += "export $it" },
    )

    private fun show(state: TemplateResultUiState) {
        compose.setContent {
            FrameflowTheme {
                TemplateResultContent(state = state, player = null, actions = actions)
            }
        }
    }

    private fun clips(count: Int) = List(count) { SlotThumb(slot = it, number = it + 1, uri = null, isVideo = it % 2 == 0, atUs = 0, replaceable = true) }

    private fun ready(slots: List<SlotThumb> = clips(8)) = TemplateResultUiState(
        stage = AutoEditStage.Ready,
        name = "Glow Up",
        frame = AspectRatio.Portrait9x16,
        slots = slots,
        texts = listOf(TextEntry("GLOW UP", "GLOW UP"), TextEntry("before", "before"), TextEntry("after", "after")),
        music = MusicChoice.Library(MusicTrack.PULSE_DRIVE.id),
        musicName = MusicTrack.PULSE_DRIVE.title,
        templateTrackId = MusicTrack.PULSE_DRIVE.id,
        musicStatus = MusicStatus.READY,
        scale = 1f,
        scaleLengthsUs = listOf(7_500_000, 11_250_000, 15_000_000, 22_500_000, 30_000_000),
        durationUs = 15_000_000,
        clipCount = 8,
        leftOut = 0,
        isPlaying = true,
    )

    private fun inSheet(sheet: String, text: String) = hasText(text) and hasClickAction() and hasAnyAncestor(hasTestTag(sheet))

    @Test
    fun theSlotStripShowsEverySlotNumbered() {
        show(ready())

        compose.onNodeWithText("Glow Up").assertIsDisplayed()
        compose.onNodeWithTag("auto_edit_preview").assertIsDisplayed()
        for (number in 1..8) {
            compose.onNodeWithContentDescription("Clip $number").performScrollTo().assertIsDisplayed()
        }
        compose.onNodeWithText("15 s · 8 clips").assertIsDisplayed()
    }

    @Test
    fun tappingASlotAsksToReplaceIt() {
        show(ready())

        compose.onNodeWithContentDescription("Clip 3").performScrollTo().performClick()

        assertEquals(listOf("replace 2"), calls)
    }

    @Test
    fun cardSlotsCannotBeReplaced() {
        val card = SlotThumb(slot = 0, number = 1, uri = null, isVideo = false, atUs = 0, replaceable = false)
        val clip = SlotThumb(slot = 1, number = 1, uri = null, isVideo = false, atUs = 0, replaceable = true)
        show(ready(slots = listOf(card, clip)))

        compose.onNodeWithContentDescription("Card 1").assertHasNoClickAction()
        compose.onNodeWithContentDescription("Clip 1").assertHasClickAction().performClick()

        assertEquals(listOf("replace 1"), calls)
    }

    @Test
    fun theTextsSheetEditsPlaceholders() {
        show(ready())

        compose.onNode(hasTestTag("result_texts") and hasText("3 texts")).performScrollTo().performClick()
        compose.onNodeWithTag("template_text_1").assertIsDisplayed().performTextReplacement("Lisbon")
        compose.waitForIdle()

        assertEquals(listOf("text 1 Lisbon"), calls)
        compose.onNode(hasContentDescription("before") and hasTestTag("template_text_1")).assertExists()
    }

    @Test
    fun oneTextShowsItsWords() {
        show(ready().copy(texts = listOf(TextEntry("GLOW UP", "Lisbon"))))

        compose.onNode(hasTestTag("result_texts") and hasText("Lisbon")).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun theDurationSheetShowsSeconds() {
        show(ready())

        compose.onNode(hasTestTag("result_duration") and hasText("×1 · 15 s")).performScrollTo().performClick()
        for (label in listOf("×0.5 · 8 s", "×0.75 · 11 s", "×1 · 15 s", "×1.5 · 23 s", "×2 · 30 s")) {
            compose.onNode(inSheet("sheet_duration", label)).performScrollTo().assertIsDisplayed()
        }
        compose.onNode(inSheet("sheet_duration", "×2 · 30 s")).performClick()

        assertEquals(listOf("scale 2.0"), calls)
    }

    @Test
    fun theMusicSheetOffersTheTemplatesTrackLibraryPhoneAndNone() {
        show(ready())

        compose.onNode(hasTestTag("result_music") and hasText("Pulse Drive")).performScrollTo().performClick()

        // The template's own track comes first, said to be the template's; then the other tracks, the phone and none.
        val choices = compose.onAllNodes(hasClickAction() and hasAnyAncestor(hasTestTag("sheet_music"))).fetchSemanticsNodes()
            .map { node -> node.config[SemanticsProperties.Text].first().text }
        assertEquals(MusicTrack.PULSE_DRIVE.title, choices.first())
        assertEquals(MusicTrack.entries.size + 2, choices.size)
        compose.onNode(inSheet("sheet_music", "Template's music")).assertExists()
        for (track in MusicTrack.entries) compose.onNode(inSheet("sheet_music", track.title)).performScrollTo().assertIsDisplayed()
        compose.onNode(inSheet("sheet_music", "No music")).performScrollTo().performClick()

        compose.onNodeWithTag("result_music").performScrollTo().performClick()
        compose.onNode(inSheet("sheet_music", "From your phone…")).performScrollTo().performClick()

        assertEquals(listOf("music None", "phone"), calls)
    }

    @Test
    fun aPhoneSongShowsByName() {
        show(ready().copy(music = MusicChoice.Phone("content://media/external/audio/media/9", "Holiday"), musicName = "Holiday"))

        compose.onNode(hasTestTag("result_music") and hasText("Holiday")).performScrollTo().performClick()

        compose.onNode(inSheet("sheet_music", "Holiday") and hasText("From your phone")).assertExists()
    }

    @Test
    fun editAndExportCallTheirActions() {
        show(ready())

        compose.onNodeWithTag("auto_edit_edit").performClick()
        compose.onNodeWithTag("auto_edit_export").performClick()

        assertEquals(listOf("edit Template edit", "export Template edit"), calls)
    }

    @Test
    fun editWaitsWhileASlotIsReplaced() {
        show(ready().copy(replacing = setOf(1)))

        compose.onNodeWithTag("template_slot_progress_1", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("auto_edit_edit").assertIsNotEnabled()
        compose.onNodeWithTag("auto_edit_export").assertIsNotEnabled()
    }

    @Test
    fun anEditWithNoClipsCannotBeSaved() {
        show(ready().copy(clipCount = 0, durationUs = 0, leftOut = 3))

        compose.onNodeWithText("0 s · 0 clips · 3 left out").assertIsDisplayed()
        compose.onNodeWithTag("auto_edit_edit").assertIsNotEnabled()
    }

    @Test
    fun lookingShowsProgress() {
        show(TemplateResultUiState(stage = AutoEditStage.Looking(1, 3), name = "Glow Up"))

        compose.onNodeWithTag("auto_edit_progress").assertIsDisplayed()
        compose.onNodeWithTag("auto_edit_edit").assertDoesNotExist()
        compose.onNodeWithTag("auto_edit_cancel").performClick()

        assertEquals(listOf("back"), calls)
    }

    @Test
    fun nothingUsableOffersBack() {
        show(TemplateResultUiState(stage = AutoEditStage.NothingReadable, name = "Glow Up"))

        compose.onNodeWithText("None of these can fill the template").assertIsDisplayed()
        compose.onNodeWithText("Pick photos or longer videos.").assertIsDisplayed()
        compose.onNodeWithText("Back").performClick()

        assertEquals(listOf("back"), calls)
    }

    @Test
    fun aMissingTemplateSaysSo() {
        show(TemplateResultUiState(stage = AutoEditStage.NothingReadable, missing = true))

        compose.onNodeWithText("This template is no longer here").assertIsDisplayed()
        compose.onNodeWithText("Pick photos or longer videos.").assertDoesNotExist()
        compose.onNodeWithText("Back").performClick()

        assertEquals(listOf("back"), calls)
    }

    @Test
    fun leftOutItemsAreCounted() {
        show(ready().copy(clipCount = 7, leftOut = 2))

        compose.onNodeWithText("15 s · 7 clips · 2 left out").assertIsDisplayed()
    }
}
