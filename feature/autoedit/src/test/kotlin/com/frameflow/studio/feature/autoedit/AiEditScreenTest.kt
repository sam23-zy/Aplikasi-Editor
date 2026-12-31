package com.frameflow.studio.feature.autoedit

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.autoedit.AutoEditEngines
import com.frameflow.studio.core.ai.autoedit.NanoAvailability
import com.frameflow.studio.core.ai.autoedit.RunFailure
import com.frameflow.studio.core.ai.autoedit.RunStage
import com.frameflow.studio.core.ai.autoedit.UsedEngine
import com.frameflow.studio.core.ai.nano.NanoError
import com.frameflow.studio.core.autoedit.ai.EditChoices
import com.frameflow.studio.core.autoedit.ai.EditEngine
import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.autoedit.plan.AutoEditStyle
import com.frameflow.studio.core.autoedit.plan.MusicChoice
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.ui.report.ReportFeature
import com.frameflow.studio.core.ui.report.ReportSubject
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AiEditScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()

    private val actions = AiEditActions(
        back = { calls += "back" },
        confirmLeave = { calls += "confirm leave" },
        stay = { calls += "stay" },
        setDescription = { calls += "description ${it.length}" },
        setEngine = { calls += "engine $it" },
        setStyle = { calls += "style $it" },
        setAspect = { calls += "aspect $it" },
        setLength = { calls += "length $it" },
        setMusic = { calls += "music $it" },
        pickFromPhone = { calls += "phone" },
        make = { calls += "make" },
        allow = { calls += "allow" },
        refuse = { calls += "refuse" },
        cancel = { calls += "cancel" },
        tryAgain = { calls += "try again" },
        changeSettings = { calls += "change settings" },
        backToEdit = { calls += "back to edit" },
        confirmDiscard = { calls += "confirm discard" },
        keepEdit = { calls += "keep edit" },
        setResultAspect = { calls += "result aspect $it" },
        setResultMusic = { calls += "result music $it" },
        togglePlay = { calls += "play" },
        seekTo = { calls += "seek $it" },
        edit = { calls += "edit" },
        export = { calls += "export" },
        openAiProviders = { calls += "ai providers" },
    )

    /** What the screen shows; a test that changes it mid-way sets it again. */
    private var state by mutableStateOf(AiEditUiState(stage = AiEditStage.Looking(0, 1)))

    private fun show(first: AiEditUiState) {
        state = first
        compose.setContent {
            FrameflowTheme {
                AiEditContent(state = state, player = null, actions = actions, clock = Clock { NOW })
            }
        }
    }

    private fun setup(
        engines: AutoEditEngines = GEMINI_ONLY,
        engine: EditEngine? = EditEngine.GEMINI,
        choices: EditChoices = EditChoices(),
    ) = AiEditUiState(stage = AiEditStage.Setup, itemCount = 5, totalUs = 134_000_000, choices = choices, engine = engine, engines = engines)

    private fun working(step: WorkStep, sent: Boolean) = setup().copy(stage = AiEditStage.Working(step, sent))

    private fun result(summary: ResultSummary = SUMMARY) = setup().copy(
        stage = AiEditStage.Result,
        result = summary,
        resultAspect = AspectChoice.R9_16,
        resultMusic = MusicChoice.Library(MusicTrack.OPEN_ROAD.id),
        durationUs = summary.durationUs,
    )

    /** A choice with [text] in the sheet tagged [sheet]. */
    private fun inSheet(sheet: String, text: String) = hasText(text) and hasClickAction() and hasAnyAncestor(hasTestTag(sheet))

    @Test
    fun lookingSaysThePhoneReadsTheClips() {
        show(AiEditUiState(stage = AiEditStage.Looking(2, 5)))

        compose.onNodeWithText("Getting your clips ready · 2 of 5").assertIsDisplayed()
        compose.onNodeWithText("The app reads your clips on the phone to choose the pictures the AI will see.").assertIsDisplayed()
        compose.onNodeWithTag("auto_edit_progress")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo(2f / 5, 0f..1f)))
        compose.onNodeWithTag("auto_edit_cancel").performClick()
        assertEquals(listOf("back"), calls)
    }

    @Test
    fun setupShowsTheDescriptionAndFiveRows() {
        show(setup())

        compose.onNodeWithText("5 clips · 2:14").assertIsDisplayed()
        compose.onNodeWithText("Describe the video you want").assertIsDisplayed()
        compose.onNodeWithTag("auto_edit_description").assertIsDisplayed()
        compose.onNodeWithTag("auto_edit_row_ai").performScrollTo().assert(hasText("AI")).assert(hasText("Gemini · Gemini 3.0 Flash"))
        for ((row, title) in listOf("style" to "Style", "aspect" to "Aspect", "length" to "Length", "music" to "Music")) {
            compose.onNodeWithTag("auto_edit_row_$row").performScrollTo().assert(hasText(title)).assert(hasText("AI chooses"))
        }
        compose.onNodeWithText("Make with AI").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun setupShowsThePickedClips() {
        val clips = listOf(
            ClipThumbnail("content://media/external/video/media/1", MediaKind.VIDEO, 0),
            ClipThumbnail("content://media/external/images/media/2", MediaKind.IMAGE, 90),
            ClipThumbnail("content://media/external/video/media/3", MediaKind.VIDEO, 0),
        )
        show(setup().copy(thumbnails = clips, unreadable = 1))

        compose.onAllNodesWithTag("auto_edit_thumbnail").assertCountEquals(3)
        compose.onNodeWithText("5 clips · 2:14 · 1 left out").assertIsDisplayed()
    }

    @Test
    fun setupRowsShowWhatWasChosen() {
        val song = MusicChoice.Phone("content://media/song", "Our song")
        show(setup(choices = EditChoices(style = AutoEditStyle.TRAVEL, aspect = AspectChoice.R4_5, lengthS = 90, music = song)))

        compose.onNodeWithTag("auto_edit_row_style").performScrollTo().assert(hasText("Travel"))
        compose.onNodeWithTag("auto_edit_row_aspect").performScrollTo().assert(hasText("4:5"))
        compose.onNodeWithTag("auto_edit_row_length").performScrollTo().assert(hasText("1 min 30 s"))
        compose.onNodeWithTag("auto_edit_row_music").performScrollTo().assert(hasText("Our song"))

        state = setup(choices = EditChoices(lengthS = 180, music = MusicChoice.None)).copy(musicStatus = MusicStatus.FINDING_BEAT)
        compose.onNodeWithTag("auto_edit_row_length").performScrollTo().assert(hasText("3 min"))
        compose.onNodeWithTag("auto_edit_row_music").performScrollTo().assert(hasText("None")).assert(hasText("Finding the beat…"))
    }

    @Test
    fun setupSheetsSetTheChoices() {
        show(setup())

        compose.onNodeWithTag("auto_edit_row_style").performScrollTo().performClick()
        for (style in listOf("AI chooses", "Cinematic", "Travel", "Music Sync")) compose.onNode(inSheet("sheet_style", style)).performScrollTo().assertIsDisplayed()
        compose.onNode(inSheet("sheet_style", "Travel")).performScrollTo().performClick()

        compose.onNodeWithTag("auto_edit_row_aspect").performScrollTo().performClick()
        for (aspect in listOf("AI chooses", "9:16", "16:9", "1:1", "4:5", "21:9")) compose.onNode(inSheet("sheet_aspect", aspect)).performScrollTo().assertIsDisplayed()
        compose.onNode(inSheet("sheet_aspect", "1:1")).performScrollTo().performClick()

        compose.onNodeWithTag("auto_edit_row_length").performScrollTo().performClick()
        for (length in listOf("AI chooses", "15 s", "30 s", "45 s", "1 min", "1 min 30 s", "3 min")) {
            compose.onNode(inSheet("sheet_length", length)).performScrollTo().assertIsDisplayed()
        }
        compose.onNode(inSheet("sheet_length", "1 min")).performScrollTo().performClick()

        compose.onNodeWithTag("auto_edit_row_music").performScrollTo().performClick()
        for (track in MusicTrack.entries) compose.onNode(inSheet("sheet_music", track.title)).performScrollTo().assertIsDisplayed()
        compose.onNode(inSheet("sheet_music", "None")).performScrollTo().performClick()
        compose.onNodeWithTag("auto_edit_row_music").performScrollTo().performClick()
        compose.onNode(inSheet("sheet_music", "From your phone…")).performScrollTo().performClick()
        compose.onNodeWithTag("auto_edit_row_music").performScrollTo().performClick()
        compose.onNode(inSheet("sheet_music", "AI chooses")).performScrollTo().performClick()

        assertEquals(listOf("style TRAVEL", "aspect R1_1", "length 60", "music None", "phone", "music null"), calls)
    }

    @Test
    fun theMusicSheetMarksWhatIsChosenAndKeepsAPhoneSong() {
        show(setup(choices = EditChoices(music = MusicChoice.Library(MusicTrack.OPEN_ROAD.id))))

        compose.onNodeWithTag("auto_edit_row_music").performScrollTo().performClick()
        compose.onNode(inSheet("sheet_music", MusicTrack.OPEN_ROAD.title)).performScrollTo().assertIsSelected()
        compose.onNode(inSheet("sheet_music", MusicTrack.WIDE_HORIZONS.title)).performScrollTo().assertIsNotSelected()
        compose.onNode(inSheet("sheet_music", "None")).performScrollTo().assertIsNotSelected()
        compose.onNode(inSheet("sheet_music", "AI chooses")).performScrollTo().assertIsNotSelected()

        val song = MusicChoice.Phone("content://media/song", "Our song")
        state = setup(choices = EditChoices(music = song))
        compose.onNode(inSheet("sheet_music", "Our song") and hasText("From your phone")).performScrollTo().assertIsSelected().performClick()
        assertEquals(listOf("music $song"), calls)
    }

    @Test
    fun descriptionStopsAtThreeHundred() {
        show(setup())

        compose.onNodeWithTag("auto_edit_description").performTextInput("a".repeat(320))

        compose.onNodeWithTag("auto_edit_description").assert(hasText("a".repeat(300)))
        compose.onNodeWithText("300/300").assertIsDisplayed()
        assertEquals("description 300", calls.last())
    }

    @Test
    fun aiRowShowsNanoStates() {
        show(setup(engines = AutoEditEngines(gemini = false, geminiModel = null, nano = NanoAvailability.DOWNLOAD_FIRST), engine = EditEngine.NANO))

        compose.onNodeWithTag("auto_edit_row_ai").performScrollTo()
            .assert(hasText("On this phone (Gemini Nano)"))
            .assert(hasText("Download first"))
        // Without a key, Gemini is offered as a key to add.
        compose.onNodeWithTag("auto_edit_row_ai").performClick()
        compose.onNode(hasText("Add key") and hasAnyAncestor(hasTestTag("sheet_ai"))).performScrollTo().performClick()
        assertEquals(listOf("ai providers"), calls)

        state = setup(engines = GEMINI_ONLY, engine = EditEngine.GEMINI)
        compose.onNodeWithTag("auto_edit_row_ai").performScrollTo().performClick()
        compose.onNode(hasText("Not on this phone") and hasAnyAncestor(hasTestTag("sheet_ai")), useUnmergedTree = true).assertIsDisplayed()
        compose.onNode(hasText("On this phone (Gemini Nano)") and hasAnyAncestor(hasTestTag("sheet_ai"))).assertIsNotEnabled()
        compose.onNode(inSheet("sheet_ai", "Gemini · Gemini 3.0 Flash")).performClick()
        assertEquals(listOf("ai providers", "engine GEMINI"), calls)
    }

    @Test
    fun makeSaysWhatIsSent() {
        show(setup())

        compose.onNodeWithText("Small pictures and the sound of your clips go to Google Gemini.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("auto_edit_make").performScrollTo().performClick()
        assertEquals(listOf("make"), calls)

        state = setup(engines = AutoEditEngines(gemini = false, geminiModel = null, nano = NanoAvailability.READY), engine = EditEngine.NANO)
        compose.onNodeWithText("Everything stays on this phone.").performScrollTo().assertIsDisplayed()

        // Until it is known which AI can make the edit, Make waits.
        state = setup(engines = GEMINI_ONLY).copy(engines = null, engine = null)
        compose.onNodeWithTag("auto_edit_make").performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun noAiShowsTheNeedsAiContent() {
        show(setup(engines = AutoEditEngines(gemini = false, geminiModel = null, nano = NanoAvailability.NOT_ON_THIS_PHONE), engine = null))

        compose.onNodeWithTag("auto_edit_needs_ai").assertIsDisplayed()
        compose.onNodeWithText("Auto Edit needs AI").assertIsDisplayed()
        compose.onNodeWithTag("auto_edit_make").assertDoesNotExist()
        compose.onNodeWithTag("auto_edit_row_ai").assertDoesNotExist()
        compose.onNodeWithTag("auto_edit_connect_gemini").performClick()
        compose.onNodeWithText("Close").performClick()
        assertEquals(listOf("ai providers", "back"), calls)
    }

    @Test
    fun workingShowsRealCounts() {
        show(working(WorkStep.Run(RunStage.Sending(3_100_000, 8_400_000)), sent = true))

        compose.onNodeWithText("Sending · 3.1 of 8.4 MB").assertIsDisplayed()
        compose.onNodeWithTag("auto_edit_progress")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo(3.1f / 8.4f, 0f..1f)))
        compose.onNodeWithText("Already sent: Google counts this request even if you stop.").assertIsDisplayed()
        compose.onNodeWithTag("auto_edit_cancel").performClick()
        assertEquals(listOf("cancel"), calls)

        state = working(WorkStep.Run(RunStage.Preparing(37, 120)), sent = false)
        compose.onNodeWithText("Preparing pictures and sound · 37 of 120").assertIsDisplayed()
        compose.onNodeWithText("Already sent: Google counts this request even if you stop.").assertDoesNotExist()

        state = working(WorkStep.Run(RunStage.Looking(12, 40)), sent = false)
        compose.onNodeWithText("Looking at pictures · 12 of 40").assertIsDisplayed()

        state = working(WorkStep.Run(RunStage.Downloading(0.42f)), sent = false)
        compose.onNodeWithText("Downloading Gemini Nano · 42%").assertIsDisplayed()

        state = working(WorkStep.Building, sent = true)
        compose.onNodeWithText("Building your edit…").assertIsDisplayed()
    }

    @Test
    fun thinkingShowsTheTimeSoFar() {
        show(working(WorkStep.Run(RunStage.Thinking(sinceMillis = NOW - 65_000)), sent = true))

        compose.onNodeWithText("The AI is editing…").assertIsDisplayed()
        compose.onNodeWithText("1:05").assertIsDisplayed()
        // No percentage while the AI edits: the bar has no end.
        compose.onNodeWithTag("auto_edit_progress")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo.Indeterminate))
    }

    @Test
    fun resultShowsTheSummaryAndItsNotes() {
        show(result())

        compose.onNodeWithTag("auto_edit_preview").assertIsDisplayed()
        compose.onNodeWithText("0:22 · 9 moments from 4 clips · Gemini").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("“A cheerful holiday vlog, from the beach to the night market.”").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Style Travel · Look Warm · Music Open Road").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("1 clip wasn't used").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("The AI made 0:22 (you asked for 0:30)").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("On this phone · without sound").assertDoesNotExist()

        state = result(
            SUMMARY.copy(
                engine = UsedEngine(EditEngine.NANO, model = null),
                look = null,
                musicTitle = null,
                unusedClips = 2,
                askedUs = null,
                withoutSound = true,
                musicFailed = true,
            ),
        )
        compose.onNodeWithText("0:22 · 9 moments from 4 clips · Gemini Nano").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Style Travel").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("2 clips weren't used").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("On this phone · without sound").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("The music couldn't be prepared, so this edit has none").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun resultRowsAndButtonsAreWired() {
        show(result())

        compose.onNodeWithTag("auto_edit_result_aspect").performScrollTo().assert(hasText("9:16")).performClick()
        compose.onNode(inSheet("sheet_result_aspect", "1:1")).performScrollTo().performClick()
        compose.onNodeWithTag("auto_edit_result_music").performScrollTo().assert(hasText("Open Road")).performClick()
        val other = MusicTrack.entries.last()
        compose.onNode(inSheet("sheet_result_music", other.title)).performScrollTo().performClick()
        compose.onNodeWithTag("auto_edit_edit").performClick()
        compose.onNodeWithTag("auto_edit_export").performClick()
        compose.onNodeWithTag("auto_edit_try_again").performClick()
        compose.onNodeWithTag("auto_edit_change_settings").performClick()
        compose.onNodeWithTag("auto_edit_report").performClick()

        compose.onNodeWithText("Report this result").assertIsDisplayed()
        assertEquals(
            listOf("result aspect R1_1", "result music ${MusicChoice.Library(other.id)}", "edit", "export", "try again", "change settings"),
            calls,
        )
    }

    @Test
    fun savingHoldsTheResultsButtons() {
        show(result().copy(saving = true))

        compose.onNodeWithTag("auto_edit_edit").assertIsNotEnabled()
        compose.onNodeWithTag("auto_edit_export").assertIsNotEnabled()
        compose.onNodeWithTag("auto_edit_try_again").assertIsNotEnabled()
        compose.onNodeWithTag("auto_edit_change_settings").assertIsNotEnabled()
    }

    @Test
    fun eachFailureHasItsMessageAndTryAgain() {
        val failures = listOf(
            AiEditStage.Failed(RunFailure.Cloud(CloudError.NoInternet)) to "No internet connection.",
            AiEditStage.Failed(RunFailure.Cloud(CloudError.TimedOut)) to "Google Gemini API didn't answer in time. Try again.",
            AiEditStage.Failed(RunFailure.Unusable) to "The AI's answer couldn't be used",
            AiEditStage.Interrupted to "Interrupted: the app closed before the AI answered",
            AiEditStage.Failed(RunFailure.Nano(NanoError.BUSY)) to "Gemini Nano is busy. Try again in a moment.",
            AiEditStage.Failed(RunFailure.Nano(NanoError.FAILED)) to "Gemini Nano couldn't make this edit.",
            AiEditStage.Failed(RunFailure.Nano(NanoError.DOWNLOAD_FAILED)) to "Gemini Nano couldn't be downloaded.",
        )
        show(setup().copy(stage = failures.first().first))

        for ((stage, message) in failures) {
            calls.clear()
            state = setup().copy(stage = stage)
            compose.onNodeWithText(message).assertIsDisplayed()
            compose.onNodeWithTag("auto_edit_try_again").assertIsEnabled().performClick()
            compose.onNodeWithTag("auto_edit_change_settings").performClick()
            assertEquals(listOf("try again", "change settings"), calls, message)
        }
    }

    @Test
    fun anEditTryAgainSetAsideCanBeShownAgain() {
        show(setup().copy(stage = AiEditStage.Failed(RunFailure.Cloud(CloudError.NoInternet))))
        compose.onNodeWithTag("auto_edit_back_to_edit").assertDoesNotExist()

        val stages = listOf(
            AiEditStage.Failed(RunFailure.Cloud(CloudError.NoInternet)),
            AiEditStage.Failed(RunFailure.Unusable),
            AiEditStage.Failed(RunFailure.Nano(NanoError.NOT_AVAILABLE)),
            AiEditStage.Interrupted,
        )
        for (stage in stages) {
            calls.clear()
            state = setup().copy(stage = stage, keptEdit = true)
            compose.onNodeWithText("Back to your edit").assertIsDisplayed().performClick()
            assertEquals(listOf("back to edit"), calls, stage.toString())
        }
    }

    @Test
    fun aKeyProblemAlsoOpensAiProviders() {
        show(setup().copy(stage = AiEditStage.Failed(RunFailure.Cloud(CloudError.KeyRejected))))

        compose.onNodeWithText("Google Gemini API didn't accept your key. Check it in Settings › AI providers.").assertIsDisplayed()
        compose.onNodeWithText("Open AI providers").performClick()
        assertEquals(listOf("ai providers"), calls)
    }

    @Test
    fun nanoMissingOffersOnlyChangeSettings() {
        for (error in listOf(NanoError.REFUSES_PICTURES, NanoError.NOT_AVAILABLE)) {
            calls.clear()
            if (error == NanoError.REFUSES_PICTURES) show(setup().copy(stage = AiEditStage.Failed(RunFailure.Nano(error))))
            else state = setup().copy(stage = AiEditStage.Failed(RunFailure.Nano(error)))

            compose.onNodeWithText("Gemini Nano isn't on this phone.").assertIsDisplayed()
            compose.onNodeWithTag("auto_edit_try_again").assertDoesNotExist()
            compose.onNodeWithTag("auto_edit_change_settings").performClick()
            assertEquals(listOf("change settings"), calls, error.name)
        }
    }

    @Test
    fun tryAgainWaitsForAnAiThatCanMakeIt() {
        show(setup(engine = null).copy(stage = AiEditStage.Failed(RunFailure.Unusable), engines = null))

        compose.onNodeWithTag("auto_edit_try_again").assertIsNotEnabled()
        compose.onNodeWithTag("auto_edit_change_settings").assertIsEnabled()

        state = result().copy(engine = null, engines = null)
        compose.onNodeWithTag("auto_edit_try_again").assertIsNotEnabled()
        compose.onNodeWithTag("auto_edit_change_settings").assertIsEnabled()
    }

    @Test
    fun aReportNamesTheAiItsModelAndTheDescription() {
        val described = result().copy(choices = EditChoices(description = "  holiday vlog  "))
        assertEquals(
            ReportSubject(ReportFeature.AUTO_EDIT, provider = "Google Gemini API", model = "Gemini 3.0 Flash", prompt = "holiday vlog"),
            reportSubject(described, SUMMARY),
        )
        assertEquals(
            ReportSubject(ReportFeature.AUTO_EDIT, provider = "Gemini Nano", model = "Gemini Nano", prompt = null),
            reportSubject(result(), SUMMARY.copy(engine = UsedEngine(EditEngine.NANO, model = null))),
        )
    }

    @Test
    fun leavingWhileWorkingAsksFirst() {
        show(working(WorkStep.Run(RunStage.Sending(1, 2)), sent = true))

        compose.onNodeWithContentDescription("Back").performClick()
        assertEquals(listOf("back"), calls)

        state = working(WorkStep.Run(RunStage.Sending(1, 2)), sent = true).copy(confirmingLeave = true)
        compose.onNodeWithText("Stop the AI edit?").assertIsDisplayed()
        compose.onNode(hasText("Already sent: Google counts this request even if you stop.") and hasAnyAncestor(isDialog())).assertIsDisplayed()
        compose.onNodeWithText("Keep going").performClick()
        compose.onNodeWithText("Stop").performClick()
        assertEquals(listOf("back", "stay", "confirm leave"), calls)
    }

    @Test
    fun systemBackWhileWorkingAsksFirst() {
        lateinit var dispatcher: OnBackPressedDispatcher
        state = working(WorkStep.Run(RunStage.Thinking(sinceMillis = NOW)), sent = true)
        compose.setContent {
            dispatcher = checkNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
            FrameflowTheme {
                AiEditContent(state = state, player = null, actions = actions, clock = Clock { NOW })
            }
        }

        compose.runOnIdle { dispatcher.onBackPressed() }
        assertEquals(listOf("back"), calls)

        state = setup()
        compose.runOnIdle { assertFalse(dispatcher.hasEnabledCallbacks(), "elsewhere Back leaves as usual") }
    }

    @Test
    fun leavingAnUnsavedEditAsksFirst() {
        show(result())

        compose.onNodeWithContentDescription("Back").performClick()
        assertEquals(listOf("back"), calls)

        state = result().copy(confirmingDiscard = true)
        compose.onNodeWithText("Discard this edit?").assertIsDisplayed()
        compose.onNode(hasText("It isn't saved yet: Edit or Export saves it as a project.") and hasAnyAncestor(isDialog())).assertIsDisplayed()
        compose.onNode(hasText("Cancel") and hasAnyAncestor(isDialog())).performClick()
        compose.onNode(hasText("Discard") and hasAnyAncestor(isDialog())).performClick()
        assertEquals(listOf("back", "keep edit", "confirm discard"), calls)
    }

    @Test
    fun systemBackOnAnUnsavedEditAsksFirst() {
        lateinit var dispatcher: OnBackPressedDispatcher
        state = result()
        compose.setContent {
            dispatcher = checkNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
            FrameflowTheme {
                AiEditContent(state = state, player = null, actions = actions, clock = Clock { NOW })
            }
        }

        compose.runOnIdle { dispatcher.onBackPressed() }
        state = setup().copy(stage = AiEditStage.Failed(RunFailure.Unusable), keptEdit = true)
        compose.runOnIdle { dispatcher.onBackPressed() }
        assertEquals(listOf("back", "back"), calls)

        state = setup().copy(stage = AiEditStage.Failed(RunFailure.Unusable))
        compose.runOnIdle { assertFalse(dispatcher.hasEnabledCallbacks(), "with no edit, Back leaves as usual") }
    }

    @Test
    fun askingShowsAutoEditsOwnConsent() {
        show(setup().copy(asking = true))

        compose.onNodeWithText("Send to Google Gemini API?").assertIsDisplayed()
        compose.onNodeWithText("Small pictures from your clips (not the whole videos) and their sound", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Allow and continue").performClick()
        assertTrue("allow" in calls)
    }

    private companion object {
        const val NOW = 1_800_000_000_000L

        val GEMINI_ONLY = AutoEditEngines(gemini = true, geminiModel = "Gemini 3.0 Flash", nano = NanoAvailability.NOT_ON_THIS_PHONE)

        val SUMMARY = ResultSummary(
            durationUs = 22_000_000,
            moments = 9,
            clipsUsed = 4,
            engine = UsedEngine(EditEngine.GEMINI, model = "Gemini 3.0 Flash"),
            summary = "A cheerful holiday vlog, from the beach to the night market.",
            style = AutoEditStyle.TRAVEL,
            look = "warm",
            musicTitle = "Open Road",
            unusedClips = 1,
            askedUs = 30_000_000,
            withoutSound = false,
            musicFailed = false,
        )
    }
}
