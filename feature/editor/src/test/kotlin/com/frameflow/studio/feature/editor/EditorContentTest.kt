package com.frameflow.studio.feature.editor

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.data.project.SaveState
import com.frameflow.studio.core.data.project.SnapshotInfo
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.preview.PreviewState
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectType
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class EditorContentTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()

    private fun show(state: EditorUiState) {
        compose.setContent {
            FrameflowTheme {
                EditorContent(
                    state = state,
                    player = null,
                    snackbar = remember { SnackbarHostState() },
                    onBack = { calls += "back" },
                    onRename = { calls += "rename:$it" },
                    onRetrySave = { calls += "retry" },
                    onDismissRecovered = { calls += "dismissRecovered" },
                    onTogglePlay = { calls += "togglePlay" },
                    onSeek = { calls += "seek:$it" },
                    onSelectClip = { calls += "select:$it" },
                    onRemoveClip = { calls += "remove:$it" },
                    onAddMedia = { calls += "add" },
                    onRelink = { assetId, kind -> calls += "relink:$assetId:$kind" },
                    onOpenHistory = { calls += "history" },
                    onRestoreVersion = { calls += "restore:$it" },
                )
            }
        }
    }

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

    private val ready = EditorUiState(
        status = EditorStatus.READY,
        projectId = "p1",
        name = "Trip",
        clips = listOf(clip(1, 5), clip(2, 3)),
        preview = PreviewState(durationUs = 8_000_000, ready = true),
    )

    private val photo = PhotoUi(
        assetId = "a9",
        uri = "content://media/external/images/media/9",
        displayName = "IMG_9.jpg",
        width = 3000,
        height = 4000,
        rotationDegrees = 90,
        sizeBytes = 2_500_000,
        dateTakenMillis = null,
        offline = false,
    )

    @Test
    fun anEmptyProject_offersToAddMedia() {
        show(ready.copy(clips = emptyList(), preview = PreviewState()))

        compose.onNodeWithText("No clips yet").assertIsDisplayed()
        compose.onNodeWithText("Add media").performClick()

        assertEquals(listOf("add"), calls)
    }

    @Test
    fun theAddTile_addsMedia() {
        show(ready)

        compose.onNodeWithContentDescription("Add media").performClick()

        assertEquals(listOf("add"), calls)
    }

    @Test
    fun tappingClips_selectsThem_andTappingTheSelectedOneClearsIt() {
        show(ready.copy(selectedClipId = "c1"))

        compose.onNodeWithContentDescription("Clip 2, 0:03").performClick()
        compose.onNodeWithContentDescription("Clip 1, 0:05").performClick()

        assertEquals(listOf("select:c2", "select:null"), calls)
    }

    @Test
    fun theSelectedClip_canBeRemoved() {
        show(ready.copy(selectedClipId = "c1"))

        compose.onNodeWithText("Remove").performClick()

        assertEquals(listOf("remove:c1"), calls)
        compose.onNodeWithText("Relink").assertDoesNotExist()
    }

    @Test
    fun anOfflineClip_isMarked_andCanBeRelinked() {
        show(ready.copy(clips = listOf(clip(1, 5), clip(2, 3, offline = true)), offlineAssetIds = setOf("a2"), selectedClipId = "c2"))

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
    fun theScrubber_seeks() {
        show(ready)

        compose.onNodeWithContentDescription("Playhead").performSemanticsAction(SemanticsActions.SetProgress) { it(2_000_000f) }

        assertEquals(listOf("seek:2000000"), calls)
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
    fun aPhotoProject_showsThePhotoAndItsDetails() {
        show(EditorUiState(status = EditorStatus.READY, projectId = "p1", name = "Portrait", type = ProjectType.PHOTO, photo = photo))

        compose.onNodeWithText("IMG_9.jpg").assertIsDisplayed()
        compose.onNodeWithText("3000 × 4000").assertIsDisplayed()
        compose.onNodeWithText("Photo editing tools arrive in Phase 3.").assertIsDisplayed()
    }

    @Test
    fun anUnavailablePhoto_canBeRelinked() {
        show(
            EditorUiState(
                status = EditorStatus.READY,
                projectId = "p1",
                name = "Portrait",
                type = ProjectType.PHOTO,
                photo = photo.copy(offline = true),
                offlineAssetIds = setOf("a9"),
            ),
        )

        compose.onNodeWithText("Photo unavailable").assertIsDisplayed()
        compose.onNodeWithText("Relink").performClick()

        assertEquals(listOf("relink:a9:IMAGE"), calls)
    }
}
