package com.frameflow.studio.feature.autoedit

import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.autoedit.plan.AutoEditOptions
import com.frameflow.studio.core.autoedit.plan.AutoEditStyle
import com.frameflow.studio.core.autoedit.plan.MusicChoice
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.AspectRatio
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AutoEditScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()

    private val actions = AutoEditActions(
        onBack = { calls += "back" },
        selectStyle = { calls += "style $it" },
        setDuration = { calls += "duration $it" },
        setMusic = { calls += "music $it" },
        pickFromPhone = { calls += "phone" },
        setAspect = { calls += "aspect $it" },
        setTransitions = { calls += "transitions $it" },
        setIntensity = { calls += "intensity $it" },
        setOriginalSound = { calls += "sound $it" },
        setOrder = { calls += "order $it" },
        setTitle = { calls += "title $it" },
        shuffle = { calls += "shuffle" },
        togglePlay = { calls += "play" },
        seekTo = { calls += "seek $it" },
        edit = { calls += "edit $it" },
        export = { calls += "export $it" },
    )

    private fun show(state: AutoEditUiState) {
        compose.setContent {
            FrameflowTheme {
                AutoEditContent(state = state, player = null, actions = actions)
            }
        }
    }

    private fun ready(
        options: AutoEditOptions = AutoEditOptions(style = AutoEditStyle.TRAVEL),
        summary: PlanSummary? = PlanSummary(28_000_000, clips = 14, leftOut = 2, frame = AspectRatio.Portrait9x16),
        musicStatus: MusicStatus = MusicStatus.READY,
        weakBeat: Boolean = false,
        saving: Boolean = false,
    ): AutoEditUiState {
        val music = options.effectiveMusic()
        return AutoEditUiState(
            stage = AutoEditStage.Ready,
            options = options,
            music = music,
            musicName = when (music) {
                is MusicChoice.Library -> MusicTrack.byId(music.trackId)?.title
                is MusicChoice.Phone -> music.name
                MusicChoice.None -> null
            },
            aspect = AspectChoice.R9_16,
            originalSound = false,
            musicStatus = musicStatus,
            summary = summary,
            weakBeat = weakBeat,
            durationUs = summary?.durationUs ?: 0,
            saving = saving,
        )
    }

    /** A choice with [text] in the sheet tagged [sheet]. */
    private fun inSheet(sheet: String, text: String) = hasText(text) and hasClickAction() and hasAnyAncestor(hasTestTag(sheet))

    @Test
    fun lookingShowsProgressAndCancel() {
        show(ready(summary = null).copy(stage = AutoEditStage.Looking(4, 12)))

        compose.onNodeWithText("Looking through your media · 4 of 12").assertIsDisplayed()
        compose.onNodeWithTag("auto_edit_progress")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo(4f / 12, 0f..1f)))
        compose.onNodeWithTag("option_music").assertDoesNotExist()
        compose.onNodeWithTag("auto_edit_cancel").performClick()
        assertEquals(listOf("back"), calls)
    }

    @Test
    fun readyShowsTheSummaryAndTheRows() {
        show(ready())

        compose.onNodeWithText("0:28 · 14 clips · 2 left out").assertIsDisplayed()
        compose.onNodeWithTag("auto_edit_preview").assertIsDisplayed()
        val rows = mapOf(
            "option_duration" to "Auto · 0:28",
            "option_music" to "Open Road",
            "option_aspect" to "9:16",
            "option_transitions" to "Style's own",
            "option_intensity" to "Medium",
            "option_order" to "As picked",
        )
        for ((tag, value) in rows) {
            compose.onNodeWithTag(tag).performScrollTo().assertIsDisplayed()
            compose.onNode(hasText(value) and hasClickAction(), useUnmergedTree = false).assertExists()
        }
        compose.onNodeWithTag("option_sound").performScrollTo().assertIsOff().performClick()
        compose.onNodeWithTag("option_title").performScrollTo().assertIsDisplayed()
        assertEquals(listOf("sound true"), calls)
    }

    @Test
    fun nothingLeftOutIsNotMentioned() {
        show(ready(summary = PlanSummary(9_000_000, clips = 1, leftOut = 0)))

        compose.onNodeWithText("0:09 · 1 clip").assertIsDisplayed()
    }

    @Test
    fun previewShuffleAndSeekAreWired() {
        show(ready())

        compose.onNodeWithTag("auto_edit_preview").performClick()
        compose.onNodeWithTag("auto_edit_shuffle").performClick()

        assertEquals(listOf("play", "shuffle"), calls)
        compose.onNodeWithTag("auto_edit_seek").assertIsDisplayed()
    }

    @Test
    fun tappingAStyleSelectsIt() {
        show(ready())

        compose.onNodeWithTag("style_gaming").performScrollTo().performClick()

        assertEquals(listOf("style GAMING"), calls)
    }

    @Test
    fun durationSheetOffersAutoAndLengths() {
        show(ready())

        compose.onNodeWithTag("option_duration").performScrollTo().performClick()

        for (choice in listOf("Auto", "15 s", "30 s", "45 s", "60 s")) compose.onNode(inSheet("sheet_duration", choice)).assertExists()
        compose.onNode(inSheet("sheet_duration", "30 s")).performClick()
        assertEquals(listOf("duration 30"), calls)
        compose.onNodeWithTag("sheet_duration").assertDoesNotExist()
    }

    @Test
    fun musicSheetListsTracksPhoneAndNone() {
        show(ready())

        compose.onNodeWithTag("option_music").performScrollTo().performClick()

        for (track in MusicTrack.entries) compose.onNode(inSheet("sheet_music", track.title)).performScrollTo().assertIsDisplayed()
        compose.onNode(inSheet("sheet_music", "From your phone…")).performScrollTo().assertIsDisplayed()
        compose.onNode(inSheet("sheet_music", "None")).performScrollTo().assertIsDisplayed()
        compose.onNode(inSheet("sheet_music", "Neon Rush")).performScrollTo().performClick()
        assertEquals(listOf("music ${MusicChoice.Library("neon-rush")}"), calls)

        compose.onNodeWithTag("option_music").performScrollTo().performClick()
        compose.onNode(inSheet("sheet_music", "From your phone…")).performScrollTo().performClick()
        assertEquals("phone", calls.last())
    }

    @Test
    fun musicSyncHasNoNone() {
        show(ready(options = AutoEditOptions(style = AutoEditStyle.MUSIC_SYNC)))

        compose.onNodeWithTag("option_music").performScrollTo().performClick()

        compose.onNode(inSheet("sheet_music", "From your phone…")).performScrollTo().assertIsDisplayed()
        compose.onNode(inSheet("sheet_music", "None")).assertDoesNotExist()
    }

    @Test
    fun musicStatusIsSaid() {
        show(ready(musicStatus = MusicStatus.PREPARING))
        compose.onNodeWithText("Preparing music…").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun findingTheBeatIsSaid() {
        show(ready(options = AutoEditOptions(music = MusicChoice.Phone("content://song", "Holiday")), musicStatus = MusicStatus.FINDING_BEAT))
        compose.onNodeWithText("Finding the beat…").performScrollTo().assertIsDisplayed()
        compose.onNode(hasText("Holiday") and hasClickAction()).assertExists()
    }

    @Test
    fun failedMusicIsSaid() {
        show(ready(musicStatus = MusicStatus.FAILED))
        compose.onNodeWithText("The music couldn't be prepared, so this edit has none").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun titleStopsAtSixtyCharacters() {
        show(ready())

        compose.onNodeWithTag("option_title").performScrollTo().performTextInput("x".repeat(80))

        compose.onNodeWithTag("option_title").assertTextEquals("x".repeat(60), includeEditableText = true)
        assertTrue(calls.isNotEmpty() && calls.all { it.startsWith("title ") })
        assertEquals("title " + "x".repeat(60), calls.last())
    }

    @Test
    fun editAndExportWaitForThePlan() {
        show(ready(summary = null))
        compose.onNodeWithTag("auto_edit_edit").assertIsNotEnabled()
        compose.onNodeWithTag("auto_edit_export").assertIsNotEnabled()
    }

    @Test
    fun editAndExportSaveWithTheStyleAndDate() {
        show(ready())

        compose.onNodeWithTag("auto_edit_edit").assertIsEnabled().performClick()
        compose.onNodeWithTag("auto_edit_export").performClick()

        assertEquals(2, calls.size)
        assertTrue(calls[0].startsWith("edit Travel · "), calls[0])
        assertTrue(calls[1].startsWith("export Travel · "), calls[1])
    }

    @Test
    fun savingHoldsTheButtons() {
        show(ready(saving = true))
        compose.onNodeWithTag("auto_edit_edit").assertIsNotEnabled()
        compose.onNodeWithTag("auto_edit_export").assertIsNotEnabled()
    }

    @Test
    fun nothingReadableOffersBack() {
        show(ready(summary = null).copy(stage = AutoEditStage.NothingReadable))

        compose.onNodeWithText("None of these files can be read").assertIsDisplayed()
        compose.onNode(hasText("Back") and hasClickAction()).performClick()
        assertEquals(listOf("back"), calls)
    }

    @Test
    fun weakBeatIsExplained() {
        show(ready(options = AutoEditOptions(music = MusicChoice.Phone("content://song", "Drone")), weakBeat = true))

        compose.onNodeWithText("This song has no steady beat, so cuts follow the style").performScrollTo().assertIsDisplayed()
    }
}
