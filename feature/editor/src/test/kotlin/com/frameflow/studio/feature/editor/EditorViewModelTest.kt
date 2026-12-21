package com.frameflow.studio.feature.editor

import androidx.lifecycle.SavedStateHandle
import androidx.media3.transformer.Composition
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.frameflow.studio.core.data.project.ProjectSession
import com.frameflow.studio.core.data.project.ProjectUnavailableException
import com.frameflow.studio.core.data.project.RecoverySource
import com.frameflow.studio.core.data.project.SaveState
import com.frameflow.studio.core.data.project.SnapshotInfo
import com.frameflow.studio.core.media.preview.CompositionFactory
import com.frameflow.studio.core.media.preview.PreviewState
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.EditorState
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.appendAssets
import com.frameflow.studio.core.model.withEditorState
import com.frameflow.studio.core.testing.FakeMediaAccess
import com.frameflow.studio.core.testing.FakePreviewPlayer
import com.frameflow.studio.core.testing.FakeProjectRepository
import com.frameflow.studio.core.testing.MainDispatcherRule
import com.frameflow.studio.core.testing.TestSessionTracker
import com.frameflow.studio.feature.editor.navigation.EditorRoute
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class EditorViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val tmp = TemporaryFolder()

    private val repository = FakeProjectRepository()
    private val access = FakeMediaAccess()
    private val players = mutableListOf<FakePreviewPlayer>()
    private val player: FakePreviewPlayer get() = players.single()
    private var sessions: TestSessionTracker? = null

    private fun TestScope.eagerScope() =
        CoroutineScope(UnconfinedTestDispatcher(testScheduler) + Job(backgroundScope.coroutineContext.job))

    private fun TestScope.recorder(): TestSessionTracker =
        sessions ?: TestSessionTracker(tmp.root, eagerScope()).also { sessions = it }

    private fun TestScope.viewModel(
        route: EditorRoute = EditorRoute("p1"),
        savedState: SavedStateHandle = SavedStateHandle(),
    ) = EditorViewModel(
        route = route,
        savedState = savedState,
        repository = repository,
        tracker = recorder().tracker,
        access = access,
        compositions = CompositionFactory(),
        playerFactory = { FakePreviewPlayer().also(players::add) },
        clock = { repository.now },
        appScope = eagerScope(),
    )

    @Test
    fun opening_restoresThePlayheadAndSelection_andRecordsTheOpenProject() = runTest {
        repository.put(threeClips(EditorState(playheadUs = 4_000_000, selectedClipId = "c2")))
        val viewModel = viewModel()

        val state = viewModel.uiState.value
        assertEquals(EditorStatus.READY, state.status)
        assertEquals("Trip", state.name)
        assertEquals(listOf("c1", "c2", "c3"), state.clips.map { it.id })
        assertEquals(listOf(5_000_000L, 3_000_000L, 2_000_000L), state.clips.map { it.durationUs })
        assertEquals("c2", state.selectedClipId)
        assertEquals(listOf(4_000_000L), player.startPositions)
        assertEquals("p1", recorder().recordedProjectId())

        viewModel.onStop()
        assertEquals(4_000_000L, repository.document("p1")!!.editorState.playheadUs)
    }

    @Test
    fun removeAndUndo_restoresTheClipOrder() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.removeClip("c2")
            assertEquals(EditorEffect.ClipRemoved("c2"), awaitItem())
        }
        assertEquals(listOf("c1", "c3"), viewModel.uiState.value.clips.map { it.id })
        assertEquals(listOf("c1", "c3"), player.compositions.last()!!.clipIds())

        viewModel.undoRemove()
        viewModel.onStop()

        assertEquals(listOf("c1", "c2", "c3"), viewModel.uiState.value.clips.map { it.id })
        val saved = repository.document("p1")!!.timeline.clips
        assertEquals(listOf("c1", "c2", "c3"), saved.map { it.id })
        assertEquals(listOf(0L, 5_000_000L, 8_000_000L), saved.map { it.startUs })
        assertEquals(listOf("c1", "c2", "c3"), player.compositions.last()!!.clipIds())
    }

    @Test
    fun unreadableMedia_isOfflineAndLeftOutOfThePreview() = runTest {
        access.unreadable += videoUri(2)
        repository.put(threeClips())
        val viewModel = viewModel()

        val state = viewModel.uiState.value
        assertEquals(setOf("a2"), state.offlineAssetIds)
        assertEquals(listOf(false, true, false), state.clips.map { it.offline })
        assertEquals(listOf("c1", "c3"), player.compositions.last()!!.clipIds())

        viewModel.selectClip("c3")
        // The preview skips the offline clip, so c3 starts right after c1.
        assertEquals(5_000_000L, player.seeks.last())
    }

    @Test
    fun removingTheLastClip_leavesAnEmptyProject_andClearsThePreview() = runTest {
        repository.put(project(video(1, seconds = 5)))
        val viewModel = viewModel()

        viewModel.removeClip("c1")

        assertTrue(viewModel.uiState.value.isEmpty)
        assertNull(player.compositions.last())
        assertTrue(player.compositions.filterNotNull().all { it.clipIds().isNotEmpty() })
    }

    @Test
    fun playheadChanges_areSavedIntoTheEditorState() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()

        player.state.value = PreviewState(positionUs = 2_500_000, durationUs = 10_000_000, ready = true)
        advanceTimeBy(ProjectSession.EDITOR_STATE_DELAY_MS + 1)
        assertEquals(2_500_000L, repository.document("p1")!!.editorState.playheadUs)

        viewModel.seekTo(7_000_000)
        viewModel.onStop()
        assertEquals(7_000_000L, player.seeks.last())
        assertEquals(7_000_000L, repository.document("p1")!!.editorState.playheadUs)
    }

    @Test
    fun selectingAClip_seeksToItsStart_andIsSaved() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()

        viewModel.selectClip("c3")
        viewModel.onStop()

        assertEquals("c3", viewModel.uiState.value.selectedClipId)
        assertEquals(8_000_000L, player.seeks.last())
        assertEquals(EditorState(playheadUs = 8_000_000, selectedClipId = "c3"), repository.document("p1")!!.editorState)

        viewModel.selectClip(null)
        assertNull(viewModel.uiState.value.selectedClipId)
    }

    @Test
    fun togglePlay_playsAndPauses() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()

        viewModel.togglePlay()
        assertTrue(viewModel.uiState.value.preview.isPlaying)
        viewModel.togglePlay()
        assertFalse(viewModel.uiState.value.preview.isPlaying)
    }

    @Test
    fun renaming_updatesTheNameAndSavesIt() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()

        viewModel.rename("  Holiday  ")
        viewModel.rename("   ")
        advanceTimeBy(ProjectSession.STRUCTURAL_DELAY_MS + 1)

        assertEquals("Holiday", viewModel.uiState.value.name)
        assertEquals("Holiday", repository.document("p1")!!.name)
    }

    @Test
    fun aFailedSave_isShown_andCanBeRetried() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        repository.saveFailure = IOException("Disk full")

        viewModel.rename("Holiday")
        advanceTimeBy(ProjectSession.STRUCTURAL_DELAY_MS + 1)
        assertEquals(SaveState.Failed, viewModel.uiState.value.saveState)

        repository.saveFailure = null
        viewModel.retrySave()
        assertEquals(SaveState.Saved, viewModel.uiState.value.saveState)
        assertEquals("Holiday", repository.document("p1")!!.name)
    }

    @Test
    fun restoringAVersion_bringsItBack_andKeepsTheReplacedStateInHistory() = runTest {
        repository.put(threeClips())
        val info = SnapshotInfo("0000000000001-autosave.json", createdAtMillis = 1, reason = "autosave", sizeBytes = 10)
        repository.snapshots["p1"] = mutableListOf(info to project(video(1, seconds = 5), name = "First cut"))
        val viewModel = viewModel()

        viewModel.loadHistory()
        assertEquals(listOf(info), viewModel.uiState.value.history)

        viewModel.effects.test {
            viewModel.restoreVersion(info.fileName)
            assertEquals(EditorEffect.ShowMessage(EditorMessage.VersionRestored), awaitItem())
        }
        assertEquals("First cut", viewModel.uiState.value.name)
        assertEquals(listOf("c1"), viewModel.uiState.value.clips.map { it.id })
        assertEquals(listOf("c1"), player.compositions.last()!!.clipIds())
        val replaced = repository.snapshots.getValue("p1").single { it.first.reason == "before-restore" }.second
        assertEquals(3, replaced.clipCount)
    }

    @Test
    fun aVersionThatCannotBeRead_isReported() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.restoreVersion("0000000000009-autosave.json")
            assertEquals(EditorEffect.ShowMessage(EditorMessage.RestoreFailed), awaitItem())
        }
        assertEquals(3, viewModel.uiState.value.clips.size)
    }

    @Test
    fun leaving_savesEverything_andClearsTheRecord() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        viewModel.seekTo(3_000_000)

        viewModel.close()

        assertEquals(3_000_000L, repository.document("p1")!!.editorState.playheadUs)
        assertNull(recorder().recordedProjectId())
        assertTrue(player.released)
    }

    @Test
    fun comingBack_rechecksMediaThatWentMissing() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        viewModel.onStop()

        access.unreadable += videoUri(3)
        viewModel.onStart()

        assertEquals(setOf("a3"), viewModel.uiState.value.offlineAssetIds)
        assertEquals(listOf("c1", "c2"), player.compositions.last()!!.clipIds())
    }

    @Test
    fun aPhotoProject_showsItsPhoto_withoutAPreviewPlayer() = runTest {
        val photo = MediaAsset(
            id = "a9",
            uri = "content://media/external/images/media/9",
            kind = MediaKind.IMAGE,
            displayName = "IMG_9.jpg",
            width = 4000,
            height = 3000,
            rotationDegrees = 90,
            sizeBytes = 2_500_000,
        )
        repository.put(document(ProjectType.PHOTO).copy(assets = listOf(photo)))
        val viewModel = viewModel()

        val state = viewModel.uiState.value
        assertEquals(ProjectType.PHOTO, state.type)
        assertEquals(photo.uri, state.photo?.uri)
        assertEquals(3000 to 4000, state.photo?.let { it.width to it.height })
        assertFalse(state.isEmpty)
        assertTrue(players.isEmpty())
    }

    @Test
    fun aProjectThatCannotBeOpened_isReported_andNotRecorded() = runTest {
        repository.openFailure = ProjectUnavailableException("p1", ProjectUnavailableException.Reason.UNREADABLE)
        val viewModel = viewModel()

        assertEquals(EditorStatus.UNAVAILABLE, viewModel.uiState.value.status)
        assertNull(recorder().recordedProjectId())
        assertTrue(players.isEmpty())
    }

    @Test
    fun aRecoveredProject_isReportedUntilDismissed() = runTest {
        repository.recovery = RecoverySource.BACKUP
        repository.put(threeClips())
        val viewModel = viewModel()

        assertTrue(viewModel.uiState.value.recovered)
        viewModel.dismissRecovered()
        assertFalse(viewModel.uiState.value.recovered)
    }

    @Test
    fun skippedItems_areReportedOnce() = runTest {
        repository.put(threeClips())
        val savedState = SavedStateHandle()

        val viewModel = viewModel(EditorRoute("p1", importSkipped = 2), savedState)
        viewModel.effects.test {
            assertEquals(EditorEffect.ShowMessage(EditorMessage.ItemsSkipped(2)), awaitItem())
            viewModel.onMediaAdded(skipped = 0)
            viewModel.onMediaAdded(skipped = 1)
            assertEquals(EditorEffect.ShowMessage(EditorMessage.ItemsSkipped(1)), awaitItem())
        }
        // Recreated after the process was ended: the import message was already shown.
        viewModel(EditorRoute("p1", importSkipped = 2), savedState).effects.test { expectNoEvents() }
    }

    private fun videoUri(n: Int) = "content://media/external/video/media/$n"

    private fun video(n: Int, seconds: Int) = MediaAsset(
        id = "a$n",
        uri = videoUri(n),
        kind = MediaKind.VIDEO,
        displayName = "VID_$n.mp4",
        mimeType = "video/mp4",
        durationUs = seconds * 1_000_000L,
        width = 1920,
        height = 1080,
    )

    private fun document(type: ProjectType = ProjectType.VIDEO, name: String = "Trip") = ProjectDocument(
        id = "p1",
        name = name,
        type = type,
        canvas = Canvas(AspectRatio.Portrait9x16, ResolutionPreset.P1080, frameRate = 30),
        createdAtMillis = 1,
        updatedAtMillis = 1,
    )

    private fun project(vararg assets: MediaAsset, name: String = "Trip", editorState: EditorState = EditorState()): ProjectDocument {
        var clip = 0
        return document(name = name)
            .appendAssets(assets.toList(), photoDurationUs = 3_000_000, newId = { "c${++clip}" }, nowMillis = 1)
            .withEditorState(editorState)
    }

    private fun threeClips(editorState: EditorState = EditorState()) =
        project(video(1, seconds = 5), video(2, seconds = 3), video(3, seconds = 2), editorState = editorState)

    private fun Composition.clipIds(): List<String> = sequences.single().editedMediaItems.map { it.mediaItem.mediaId }
}
