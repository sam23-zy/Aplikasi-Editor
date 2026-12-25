package com.frameflow.studio.feature.editor.captions

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextRange
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.CaptionPosition
import com.frameflow.studio.core.model.CaptionStyle
import com.frameflow.studio.core.model.TextClip
import com.frameflow.studio.feature.editor.RecordingActions
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class CaptionsPanelTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()
    private val two = listOf(TextClip("q1", 1_000_000, 2_000_000, "One"), TextClip("q2", 65_500_000, 1_500_000, "Two"))
    private var captions by mutableStateOf(captionsOf(two))
    private var playheadUs by mutableLongStateOf(0L)

    private fun captionsOf(cues: List<TextClip>, selectedId: String? = null, canAdd: Boolean = true) = CaptionsUi(
        cues = cues,
        selectedId = selectedId,
        canAdd = canAdd,
        style = CaptionStyle(),
        projectUs = 120_000_000,
        fonts = emptyList(),
        missingFont = false,
    )

    private fun show() {
        compose.setContent {
            FrameflowTheme {
                CaptionsPanel(captions = captions, playheadUs = playheadUs, actions = RecordingActions(calls))
            }
        }
    }

    private val onScreen = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "On screen")

    @Test
    fun autoCaptionsComesFirstAndOpensTheSheet() {
        captions = captionsOf(emptyList())
        show()

        compose.onNodeWithTag("caption_auto").assertTextContains("Auto captions").performClick()

        assertEquals(listOf("openAutoCaptions"), calls)
    }

    @Test
    fun listsCuesWithTimes() {
        show()

        compose.onNodeWithTag("cue_0").assertTextContains("One").assertTextContains("0:01.0 – 0:03.0")
        compose.onNodeWithTag("cue_1").assertTextContains("Two").assertTextContains("1:05.5 – 1:07.0")
    }

    @Test
    fun highlightsTheCueAtThePlayhead() {
        captions = captionsOf((0 until 30).map { TextClip("q$it", it * 2_000_000L, 1_000_000, "Cue $it") })
        playheadUs = 48_500_000
        show()

        compose.onNodeWithTag("cue_24").assertIsDisplayed().assert(onScreen)
        playheadUs = 2_500_000
        compose.onNodeWithTag("cue_1").assertIsDisplayed().assert(onScreen)
        compose.onNodeWithTag("cue_0").assert(!onScreen)
    }

    @Test
    fun tappingACueSeeks() {
        show()

        compose.onNodeWithTag("cue_1").performClick()

        assertEquals(listOf("selectCaption:q2"), calls)
        compose.onNodeWithTag("cue_words").assertIsDisplayed()
    }

    @Test
    fun typingIsCommittedOnDone() {
        show()
        compose.onNodeWithTag("cue_0").performClick()
        captions = captions.copy(selectedId = "q1")

        compose.onNodeWithTag("cue_words").performTextReplacement("Hi there")
        compose.waitForIdle()
        assertEquals(listOf("selectCaption:q1"), calls, "nothing is kept while typing")

        compose.onNodeWithTag("cue_words").performImeAction()
        compose.waitForIdle()
        assertEquals(listOf("selectCaption:q1", "captionText:q1:Hi there"), calls)
    }

    @Test
    fun leavingAFieldKeepsItsWords() {
        show()
        compose.onNodeWithTag("cue_0").performClick()
        compose.onNodeWithTag("cue_words").performTextReplacement("Hi there")

        // Tapping another cue leaves the first one's field, which keeps what was typed.
        compose.onNodeWithTag("cue_1").performClick()
        compose.waitForIdle()

        assertEquals(1, calls.count { it == "captionText:q1:Hi there" }, "$calls")
        assertTrue("selectCaption:q2" in calls)
        compose.onNodeWithTag("cue_words").assertTextContains("Two")
    }

    @Test
    fun addOpensTheNewCueForTyping() {
        show()

        compose.onNodeWithTag("caption_add").performScrollTo().performClick()
        // The editor adds the cue at the playhead and selects it.
        captions = captionsOf(listOf(TextClip("q3", 0, 1_000_000, "Caption")) + two, selectedId = "q3")
        compose.waitForIdle()

        compose.onNodeWithTag("cue_words")
            .assertIsFocused()
            .assertTextContains("Caption")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.TextSelectionRange, TextRange(0, 7)))
        assertEquals(listOf("addCaption"), calls)
    }

    @Test
    fun theStyleClosesWhenTheCaptionsGo() {
        show()
        compose.onNodeWithTag("caption_style").performScrollTo().performClick()
        compose.onNodeWithTag("caption_style_panel").assertIsDisplayed()

        // Undone back to before there were captions, then imported again.
        captions = captionsOf(emptyList())
        compose.onNodeWithText("No captions yet", substring = true).assertIsDisplayed()
        captions = captionsOf(two)

        compose.onNodeWithTag("cue_0").assertIsDisplayed()
    }

    @Test
    fun cuesCannotGoBeforeTheStart() {
        captions = captionsOf(listOf(TextClip("q1", 0, 1_000_000, "One")))
        show()

        compose.onNodeWithTag("caption_shift_back").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("caption_shift_forward").performScrollTo().assertIsEnabled()
    }

    @Test
    fun shiftButtonsShiftAll() {
        show()

        compose.onNodeWithTag("caption_shift_back").performScrollTo().performClick()
        compose.onNodeWithTag("caption_shift_forward").performScrollTo().performClick()

        assertEquals(listOf("shiftCaptions:-100000", "shiftCaptions:100000"), calls)
    }

    @Test
    fun addIsUnavailableInsideACue() {
        captions = captionsOf(two, canAdd = false)
        show()
        compose.onNodeWithTag("caption_add").assertIsNotEnabled()

        captions = captionsOf(two, canAdd = true)
        compose.onNodeWithTag("caption_add").assertIsEnabled().performClick()

        assertEquals(listOf("addCaption"), calls)
    }

    @Test
    fun cueButtonsActOnTheSelectedCue() {
        show()
        for (tag in listOf("caption_delete", "caption_start", "caption_end")) {
            compose.onNodeWithTag(tag).performScrollTo().assertIsNotEnabled()
        }

        captions = captionsOf(two, selectedId = "q2")
        compose.onNodeWithTag("caption_start").performScrollTo().performClick()
        compose.onNodeWithTag("caption_end").performScrollTo().performClick()
        compose.onNodeWithTag("caption_delete").performScrollTo().performClick()

        assertEquals(listOf("captionStart:q2", "captionEnd:q2", "deleteCaption:q2"), calls)
    }

    @Test
    fun importAndExportAskForAFile() {
        show()

        compose.onNodeWithTag("caption_import").performScrollTo().performClick()
        compose.onNodeWithTag("caption_export").performScrollTo().performClick()

        assertEquals(listOf("importSrt", "exportSrt"), calls)
    }

    @Test
    fun withoutCuesItSaysHowToStart() {
        captions = captionsOf(emptyList())
        show()

        compose.onNodeWithText("No captions yet", substring = true).assertIsDisplayed()
        compose.onNodeWithTag("caption_export").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("caption_style").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("caption_import").performScrollTo().assertIsEnabled()
    }

    @Test
    fun styleOpensItsPanel() {
        show()

        compose.onNodeWithTag("caption_style").performScrollTo().performClick()
        compose.onNodeWithTag("caption_style_panel").assertIsDisplayed()
        compose.onNodeWithText("Position").performScrollTo().performClick()
        compose.onNodeWithText("Top").performScrollTo().performClick()

        assertTrue(calls.single().startsWith("captionStyle:"), "$calls")
        assertTrue("position=${CaptionPosition.TOP}" in calls.single(), calls.single())
        compose.onNodeWithContentDescription("Done").performClick()
        compose.onNodeWithTag("cue_0").assertIsDisplayed()
    }

    @Test
    fun replaceOrAddIsAsked() {
        compose.setContent {
            FrameflowTheme {
                CaptionImportDialog(ask = CaptionImportUi(incoming = 12, existing = 3), onAnswer = { calls += "answer:$it" })
            }
        }

        compose.onNodeWithText("Add").performClick()
        compose.onNodeWithText("Replace").performClick()
        compose.onNodeWithText("Cancel").performClick()

        assertEquals(listOf("answer:false", "answer:true", "answer:null"), calls)
    }
}
