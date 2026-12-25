package com.frameflow.studio.feature.editor

import androidx.activity.ComponentActivity
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.data.project.SaveState
import com.frameflow.studio.core.data.project.SnapshotInfo
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.preview.PreviewState
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.Easing
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.feature.editor.keyframes.KeyframesUi
import com.frameflow.studio.feature.editor.work.EditorWork
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class EditorContentTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val calls = mutableListOf<String>()

    /** What the screen shows; tests change it to play the view model's part. */
    private var current by mutableStateOf(EditorUiState())

    private fun show(state: EditorUiState) {
        current = state
        compose.setContent {
            FrameflowTheme {
                EditorContent(
                    state = current,
                    player = null,
                    snackbar = remember { SnackbarHostState() },
                    actions = remember { RecordingActions(calls) },
                )
            }
        }
    }

    private fun pressBack() = compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }

    private fun clip(n: Int, seconds: Int, offline: Boolean = false, startUs: Long = 0) = ClipUi(
        clip = Clip("c$n", "a$n", startUs = startUs, sourceStartUs = 0, sourceEndUs = seconds * 1_000_000L),
        asset = MediaAsset(
            id = "a$n",
            uri = "content://media/external/video/media/$n",
            kind = MediaKind.VIDEO,
            displayName = "VID_$n.mp4",
            durationUs = seconds * 1_000_000L,
        ),
        offline = offline,
    )

    /** [clipId] selected, as the view model reports a selected main clip. */
    private fun EditorUiState.selecting(clipId: String) =
        copy(selectedClipId = clipId, selection = clips.first { it.id == clipId }.let(Selection::MainClip))

    private val ready = EditorUiState(
        status = EditorStatus.READY,
        projectId = "p1",
        name = "Trip",
        // The main track is packed: the second clip starts where the first ends.
        clips = listOf(clip(1, 5), clip(2, 3, startUs = 5_000_000)),
        preview = PreviewState(durationUs = 8_000_000, ready = true),
        durationUs = 8_000_000,
    )

    @Test
    fun exportButtonOnlyWithSomethingToExport() {
        show(ready.copy(clips = emptyList(), preview = PreviewState()))
        compose.onNodeWithContentDescription("Export").assertDoesNotExist()

        current = ready.copy(type = ProjectType.PHOTO, clips = emptyList(), photo = null)
        compose.onNodeWithContentDescription("Export").assertDoesNotExist()

        current = ready.copy(
            type = ProjectType.PHOTO,
            clips = emptyList(),
            photo = PhotoUi("a9", "content://media/external/images/media/9", "IMG_9.jpg", 3000, 4000, 0, 2_500_000, null, offline = false),
        )
        compose.onNodeWithContentDescription("Export").assertIsDisplayed()

        current = ready
        compose.onNodeWithContentDescription("Export").performClick()

        assertEquals(listOf("export"), calls)
    }

    @Test
    fun anEmptyProject_offersToAddMedia() {
        show(ready.copy(clips = emptyList(), preview = PreviewState()))

        compose.onNodeWithText("No clips yet").assertIsDisplayed()
        compose.onNodeWithText("Add media").performClick()

        assertEquals(listOf("add"), calls)
        compose.onNodeWithTag("timeline").assertDoesNotExist()
        compose.onNodeWithTag("tool_ratio").assertDoesNotExist()
    }

    @Test
    fun theAddTile_addsMedia() {
        show(ready)

        compose.onNodeWithContentDescription("Add media").performClick()

        assertEquals(listOf("add"), calls)
    }

    @Test
    fun tappingClips_selectsThem_andTappingTheSelectedOneClearsIt() {
        // The playhead sits mid-screen; at 4 s both clips are in view.
        show(ready.copy(selectedClipId = "c1", playheadUs = 4_000_000))

        compose.onNodeWithContentDescription("Clip 2, 0:03").performClick()
        compose.onNodeWithContentDescription("Clip 1, 0:05").performClick()

        assertEquals(listOf("select:c2", "select:null"), calls)
    }

    @Test
    fun theSelectedClip_canBeDeleted() {
        show(ready.selecting("c1"))

        // More tools than fit across scroll sideways.
        compose.onNodeWithText("Delete").performScrollTo().performClick()

        assertEquals(listOf("remove:c1"), calls)
        compose.onNodeWithText("Relink").assertDoesNotExist()
    }

    @Test
    fun anOfflineClip_isMarked_andCanBeRelinked() {
        show(
            ready.copy(
                clips = listOf(clip(1, 5), clip(2, 3, offline = true, startUs = 5_000_000)),
                offlineAssetIds = setOf("a2"),
                playheadUs = 4_000_000,
            ).selecting("c2"),
        )

        compose.onNodeWithContentDescription("Clip 2, 0:03, offline").assertIsDisplayed()
        compose.onNodeWithText("Relink").performClick()

        assertEquals(listOf("relink:a2:VIDEO"), calls)
    }

    @Test
    fun thePlayButton_togglesPlayback() {
        show(ready)

        compose.onNodeWithContentDescription("Play").performClick()

        assertEquals(listOf("togglePlay"), calls)
    }

    @Test
    fun withEveryClipOffline_thereIsNothingToPlay() {
        show(ready.copy(clips = listOf(clip(1, 5, offline = true)), offlineAssetIds = setOf("a1"), preview = PreviewState()))

        compose.onNodeWithText("Media offline").assertIsDisplayed()
        compose.onNodeWithContentDescription("Play").assertIsNotEnabled()
    }

    @Test
    fun aPreviewThatCannotPlayItsLayers_saysTheExportStillHasThem() {
        show(ready.copy(clips = listOf(clip(1, 5)), preview = PreviewState(failed = true, layered = true)))

        compose.onNodeWithText("This phone can't preview these layers together. The export still includes them.").assertIsDisplayed()
    }

    @Test
    fun aPreviewThatFailsWithOneLayer_saysTheMediaCannotPlay() {
        show(ready.copy(clips = listOf(clip(1, 5)), preview = PreviewState(failed = true)))

        compose.onNodeWithText("This media can't be played").assertIsDisplayed()
    }

    @Test
    fun theTimelinePlayhead_canBeSetWithoutDragging() {
        show(ready)

        compose.onNodeWithContentDescription("Playhead").performSemanticsAction(SemanticsActions.SetProgress) { it(2_000_000f) }

        assertEquals(listOf("scrub:2000000", "scrubEnd"), calls)
    }

    @Test
    fun tappingThePicture_togglesPlayback() {
        show(ready)

        compose.onNodeWithTag("preview_stage").performClick()

        assertEquals(listOf("togglePlay"), calls)
    }

    @Test
    fun undoRedoFollowTheHistory() {
        show(ready)
        compose.onNodeWithContentDescription("Undo").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Redo").assertIsNotEnabled()

        current = ready.copy(canUndo = true)
        compose.onNodeWithContentDescription("Redo").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Undo").performClick()
        current = ready.copy(canRedo = true)
        compose.onNodeWithContentDescription("Undo").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Redo").performClick()

        assertEquals(listOf("undo", "redo"), calls)
    }

    @Test
    fun frameStepButtons() {
        show(ready)

        compose.onNodeWithContentDescription("Next frame").performClick()
        compose.onNodeWithContentDescription("Previous frame").performClick()

        assertEquals(listOf("step:1", "step:-1"), calls)
    }

    @Test
    fun theTime_showsThePlayheadAndTheLength() {
        show(ready.copy(playheadUs = 2_500_000))

        compose.onNodeWithText("00:02:15 / 00:08:00").assertIsDisplayed()
    }

    @Test
    fun goToTimeAcceptsATimecode_andExplainsABadOne() {
        show(ready.copy(playheadUs = 2_500_000))

        compose.onNodeWithText("00:02:15 / 00:08:00").performClick()
        compose.onNode(hasSetTextAction()).assertTextEquals("00:02:15")
        compose.onNode(hasSetTextAction()).performTextReplacement("1:75")
        compose.onNodeWithText("Not a time", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Go").assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextReplacement("00:04:00")
        compose.onNodeWithText("Not a time", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Go").performClick()

        assertEquals(listOf("goTo:00:04:00"), calls)
        compose.onNodeWithText("Go to time").assertDoesNotExist()
    }

    @Test
    fun fullScreenOpensAndBackCloses() {
        show(ready)

        compose.onNodeWithContentDescription("Full screen").performClick()
        compose.onNodeWithContentDescription("Exit full screen").assertIsDisplayed()
        compose.onNodeWithText("Trip").assertDoesNotExist()
        compose.onNodeWithTag("timeline").assertDoesNotExist()
        compose.onNodeWithContentDescription("Playhead").performSemanticsAction(SemanticsActions.SetProgress) { it(4_000_000f) }
        pressBack()
        compose.onNodeWithContentDescription("Exit full screen").assertDoesNotExist()
        compose.onNodeWithText("Trip").assertIsDisplayed()

        compose.onNodeWithContentDescription("Full screen").performClick()
        compose.onNodeWithContentDescription("Exit full screen").performClick()
        compose.onNodeWithTag("timeline").assertIsDisplayed()

        assertEquals(listOf("scrub:4000000", "scrubEnd"), calls)
    }

    @Test
    fun back_closesAnOpenPanelFirst() {
        show(ready.copy(selectedClipId = "c1", tool = EditorTool.SPEED))

        pressBack()

        assertEquals(listOf("tool:null"), calls)
    }

    @Test
    fun keyframeButtonSitsByTheTime_forTheSelectionUnderThePlayhead() {
        show(ready.copy(selectedClipId = "c1", selection = Selection.MainClip(ready.clips.first())))
        compose.onNodeWithContentDescription("Add keyframe").assertDoesNotExist()

        current = ready.copy(
            selectedClipId = "c1",
            selection = Selection.MainClip(ready.clips.first()),
            keyframes = KeyframesUi("c1", timesUs = listOf(0), atPlayhead = Easing.SMOOTH, canToggle = true),
        )
        compose.onNodeWithContentDescription("Remove keyframe").performClick()
        compose.onNodeWithText("Smooth").performClick()

        assertEquals(listOf("toggleKeyframe", "easing:LINEAR"), calls)
    }

    @Test
    fun crop_opensOverThePreview_andDoneAppliesOnce() {
        show(ready.copy(selectedClipId = "c1", selection = Selection.MainClip(ready.clips.first()), tool = EditorTool.CROP))

        compose.onNodeWithTag("crop_stage").assertIsDisplayed()
        compose.onNodeWithTag("timeline").assertDoesNotExist()
        compose.onNodeWithContentDescription("Play").assertDoesNotExist()
        compose.onNodeWithText("Rotate").performClick()
        compose.onNodeWithContentDescription("Done").performClick()

        assertEquals(listOf("transform:c1:${ClipTransform(rotationDegrees = 90)}", "tool:null"), calls)
    }

    @Test
    fun touchesOnTheCropEditor_doNotReachThePreviewUnderIt() {
        show(ready.copy(selectedClipId = "c1", selection = Selection.MainClip(ready.clips.first()), tool = EditorTool.CROP))

        // Its heading and its stage lie over the preview's time and picture.
        compose.onNodeWithText("Crop").performClick()
        compose.onNodeWithTag("crop_stage").performTouchInput { click(Offset(width / 2f, 4f)) }

        assertEquals(emptyList(), calls)
    }

    @Test
    fun back_leavesTheCropWithoutApplyingIt() {
        show(ready.copy(selectedClipId = "c1", selection = Selection.MainClip(ready.clips.first()), tool = EditorTool.CROP))
        compose.onNodeWithText("Flip horizontal").performClick()

        pressBack()

        assertEquals(listOf("tool:null"), calls)
    }

    @Test
    fun theSaveHint_followsTheSession() {
        show(ready.copy(saveState = SaveState.Pending))

        compose.onNodeWithText("Saving…").assertIsDisplayed()
    }

    @Test
    fun aFailedSave_offersRetry() {
        show(ready.copy(saveState = SaveState.Failed))

        compose.onNodeWithText("Not saved").assertIsDisplayed()
        compose.onNodeWithText("Retry").performClick()

        assertEquals(listOf("retry"), calls)
    }

    @Test
    fun aRecoveredProject_isExplained_untilDismissed() {
        show(ready.copy(recovered = true))

        compose.onNodeWithText("Recovered from a backup", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Dismiss").performClick()

        assertEquals(listOf("dismissRecovered"), calls)
    }

    @Test
    fun aProjectThatCannotBeOpened_explainsAndGoesBack() {
        show(EditorUiState(status = EditorStatus.UNAVAILABLE, projectId = "p1"))

        compose.onNodeWithText("This project can't be opened").assertIsDisplayed()
        compose.onNodeWithText("Go back").performClick()

        assertEquals(listOf("back"), calls)
    }

    @Test
    fun tappingTheName_renamesTheProject() {
        show(ready)

        compose.onNodeWithText("Trip").performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("Holiday")
        compose.onNodeWithText("Rename").performClick()

        assertEquals(listOf("rename:Holiday"), calls)
    }

    @Test
    fun versionHistory_listsVersions_andRestoresOneAfterConfirming() {
        val versions = listOf(
            SnapshotInfo("0000000000002-autosave.json", createdAtMillis = 2_000, reason = "autosave", sizeBytes = 10),
            SnapshotInfo("0000000000001-open.json", createdAtMillis = 1_000, reason = "open", sizeBytes = 10),
        )
        show(ready.copy(history = versions))

        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Version history").performClick()
        compose.onNodeWithText("Autosave").assertIsDisplayed()
        compose.onNodeWithText("Opened").assertIsDisplayed()
        compose.onAllNodesWithText("Restore")[1].performClick()
        compose.onNodeWithText("Restore this version?").assertIsDisplayed()
        val confirmDialog = isDialog() and hasAnyDescendant(hasText("Restore this version?"))
        compose.onNode(hasText("Restore") and hasAnyAncestor(confirmDialog)).performClick()

        assertEquals(listOf("history", "restore:0000000000001-open.json"), calls)
    }

    @Test
    fun workShowsItsDialog_andCancelStopsIt() {
        show(ready.copy(work = EditorWork.Reversing(0.25f)))

        compose.onNodeWithText("Reversing… 25%").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()

        current = ready.copy(work = EditorWork.FindingScenes(0.5f))
        compose.onNodeWithText("Finding scenes… 50%").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()

        assertEquals(listOf("cancelWork", "cancelWork"), calls)
    }

    @Test
    fun noWorkShowsNoDialog() {
        show(ready)

        compose.onNode(isDialog()).assertDoesNotExist()
    }

    @Test
    fun theEditorAsksBeforeSendingToAProvider() {
        show(ready.copy(consent = AiProviderId.GROQ))

        compose.onNodeWithText("Send to Groq?").assertIsDisplayed()
        compose.onNode(hasText("api.groq.com", substring = true) and hasAnyAncestor(isDialog())).assertExists()
        compose.onNodeWithText("Allow and continue").performClick()
        compose.onNodeWithText("Cancel").performClick()

        assertEquals(listOf("allowCloud", "refuseCloud"), calls)
        current = ready
        compose.onNode(isDialog()).assertDoesNotExist()
    }
}
