package com.frameflow.studio.feature.editor

import android.graphics.Bitmap
import android.graphics.Color
import androidx.lifecycle.SavedStateHandle
import androidx.media3.transformer.Composition
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.data.looks.LutImport
import com.frameflow.studio.core.data.looks.SavedLut
import com.frameflow.studio.core.data.project.ProjectSession
import com.frameflow.studio.core.data.project.ProjectUnavailableException
import com.frameflow.studio.core.data.project.RecoverySource
import com.frameflow.studio.core.data.project.SaveState
import com.frameflow.studio.core.data.project.SnapshotInfo
import com.frameflow.studio.core.media.audio.Waveform
import com.frameflow.studio.core.media.color.BuiltInLooks
import com.frameflow.studio.core.media.color.BuiltInLutSource
import com.frameflow.studio.core.media.color.InvalidLutException
import com.frameflow.studio.core.media.gl.ColorGradeEffect
import com.frameflow.studio.core.media.photo.PhotoSpec
import com.frameflow.studio.core.media.preview.CompositionFactory
import com.frameflow.studio.core.media.preview.PreviewState
import com.frameflow.studio.core.model.Adjustments
import com.frameflow.studio.core.model.AppSettings
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.EditorState
import com.frameflow.studio.core.model.FilterChoice
import com.frameflow.studio.core.model.ImageLayer
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.PhotoEdit
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.TextClip
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.Transition
import com.frameflow.studio.core.model.TransitionKind
import com.frameflow.studio.core.model.TrimEdge
import com.frameflow.studio.core.model.TrimRange
import com.frameflow.studio.core.model.addAudio
import com.frameflow.studio.core.model.addCaption
import com.frameflow.studio.core.model.addImageLayers
import com.frameflow.studio.core.model.addText
import com.frameflow.studio.core.model.appendAssets
import com.frameflow.studio.core.model.placeClip
import com.frameflow.studio.core.model.setTransition
import com.frameflow.studio.core.model.withEditorState
import com.frameflow.studio.core.testing.FakeLookLibrary
import com.frameflow.studio.core.testing.FakeLookPictures
import com.frameflow.studio.core.testing.FakeMediaAccess
import com.frameflow.studio.core.testing.FakePhotoPreview
import com.frameflow.studio.core.testing.FakePreviewPlayer
import com.frameflow.studio.core.testing.FakeProjectRepository
import com.frameflow.studio.core.testing.FakeSettingsRepository
import com.frameflow.studio.core.testing.FakeWaveformSource
import com.frameflow.studio.core.testing.MainDispatcherRule
import com.frameflow.studio.core.testing.TestSessionTracker
import com.frameflow.studio.core.testing.testMediaLocator
import com.frameflow.studio.feature.editor.navigation.EditorRoute
import com.frameflow.studio.feature.editor.navigation.EditorStartTool
import java.io.IOException
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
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
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class EditorViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val tmp = TemporaryFolder()

    private val repository = FakeProjectRepository()
    private val access = FakeMediaAccess()
    private val settings = FakeSettingsRepository()
    private val looks = FakeLookLibrary()
    private val pictures = FakeLookPictures()
    private val waveforms = FakeWaveformSource()
    private var nextId = 0
    private val players = mutableListOf<FakePreviewPlayer>()
    private val player: FakePreviewPlayer get() = players.single()
    private val photoPreviews = mutableListOf<FakePhotoPreview>()
    private val covers = mutableListOf<PhotoSpec>()
    private var coverJpeg: ByteArray? = byteArrayOf(1, 2, 3)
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
        locator = testMediaLocator(tmp.root),
        compositions = CompositionFactory(BuiltInLutSource(), testMediaLocator(tmp.root)),
        playerFactory = { FakePreviewPlayer().also(players::add) },
        compute = main.dispatcher,
        photoPreviews = { FakePhotoPreview().also(photoPreviews::add) },
        covers = { spec ->
            covers += spec
            coverJpeg
        },
        looks = looks,
        pictures = pictures,
        waveforms = waveforms,
        settings = settings,
        ids = IdGenerator { "n${++nextId}" },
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
        assertEquals(4_000_000L, repository.stored("p1")!!.editorState.playheadUs)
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

        viewModel.undo()
        viewModel.onStop()

        assertEquals(listOf("c1", "c2", "c3"), viewModel.uiState.value.clips.map { it.id })
        val saved = repository.stored("p1")!!.timeline.clips
        assertEquals(listOf("c1", "c2", "c3"), saved.map { it.id })
        assertEquals(listOf(0L, 5_000_000L, 8_000_000L), saved.map { it.startUs })
        assertEquals(listOf("c1", "c2", "c3"), player.compositions.last()!!.clipIds())
    }

    @Test
    fun unreadableMedia_isOfflineAndAGapInThePreview() = runTest {
        access.unreadable += videoUri(2)
        repository.put(threeClips())
        val viewModel = viewModel()

        val state = viewModel.uiState.value
        assertEquals(setOf("a2"), state.offlineAssetIds)
        assertEquals(listOf(false, true, false), state.clips.map { it.offline })
        val items = player.compositions.last()!!.sequences.first().editedMediaItems
        assertEquals(listOf("c1", "c3"), player.compositions.last()!!.clipIds())
        assertEquals(3_000_000L, items[1].durationUs, "the offline clip's gap")
    }

    @Test
    fun onlyContentChangesRebuildThePreview() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        val built = player.compositions.size

        viewModel.seekTo(3_000_000)
        viewModel.selectClip("c2")
        viewModel.setTimelineZoom(120f)
        viewModel.rename("Holiday")
        assertEquals(built, player.compositions.size, "nothing that is heard or seen changed")

        viewModel.setVolume("c2", 0.5f)
        assertEquals(built + 1, player.compositions.size)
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
        assertEquals(2_500_000L, repository.stored("p1")!!.editorState.playheadUs)

        viewModel.seekTo(7_000_000)
        viewModel.onStop()
        assertEquals(7_000_000L, player.seeks.last())
        assertEquals(7_000_000L, repository.stored("p1")!!.editorState.playheadUs)
    }

    @Test
    fun selectingAClip_keepsThePlayhead_andIsSaved() = runTest {
        repository.put(threeClips(EditorState(playheadUs = 6_000_000)))
        val viewModel = viewModel()

        viewModel.selectClip("c3")
        viewModel.onStop()

        assertEquals("c3", viewModel.uiState.value.selectedClipId)
        assertTrue(player.seeks.isEmpty())
        assertEquals(EditorState(playheadUs = 6_000_000, selectedClipId = "c3"), repository.stored("p1")!!.editorState)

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
        assertEquals("Holiday", repository.stored("p1")!!.name)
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
        assertEquals("Holiday", repository.stored("p1")!!.name)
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

        assertEquals(3_000_000L, repository.stored("p1")!!.editorState.playheadUs)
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
    fun setClipGrade_isOneUndoStepAndRebuildsThePreview() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        val loads = player.compositions.size
        val grade = ColorGrade(adjustments = Adjustments(contrast = 0.3f))

        viewModel.setClipGrade("c2", grade)

        assertEquals(grade, viewModel.clip("c2").clip.grade)
        assertEquals(loads + 1, player.compositions.size)
        assertEquals(1, player.compositions.last()!!.gradeEffectsOf("c2"))
        assertEquals(0, player.compositions.last()!!.gradeEffectsOf("c1"))

        viewModel.undo()
        assertEquals(ColorGrade(), viewModel.clip("c2").clip.grade)
        assertFalse(viewModel.uiState.value.canUndo)
        assertEquals(0, player.compositions.last()!!.gradeEffectsOf("c2"))
        viewModel.onStop()
        assertEquals(ColorGrade(), repository.stored("p1")!!.timeline.clips.single { it.id == "c2" }.grade)
    }

    @Test
    fun adjustIsOfferedForVisualClipsOnly() = runTest {
        access.unreadable += videoUri(2)
        repository.put(project(video(1, seconds = 5), video(2, seconds = 3), photo(3)))
        val viewModel = viewModel()

        viewModel.openTool(EditorTool.ADJUST)
        assertNull(viewModel.uiState.value.tool, "nothing is selected")

        viewModel.selectClip("c1")
        viewModel.openTool(EditorTool.ADJUST)
        assertEquals(EditorTool.ADJUST, viewModel.uiState.value.tool, "a video clip")
        viewModel.selectClip("c3")
        viewModel.openTool(EditorTool.ADJUST)
        assertEquals(EditorTool.ADJUST, viewModel.uiState.value.tool, "a photo clip")
        viewModel.selectClip("c2")
        viewModel.openTool(EditorTool.ADJUST)
        assertNull(viewModel.uiState.value.tool, "an offline clip")

        viewModel.setClipGrade("c2", ColorGrade(adjustments = Adjustments(contrast = 0.3f)))
        assertEquals(ColorGrade(), viewModel.clip("c2").clip.grade, "an offline clip keeps its colour")
    }

    @Test
    fun importedLutIsApplied() = runTest {
        repository.put(photoProject())
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.FILTERS)
        assertEquals(EditorTool.FILTERS, viewModel.uiState.value.tool)

        viewModel.importLut("content://files/teal.cube", "teal.cube")

        assertEquals(listOf("content://files/teal.cube"), looks.imported)
        assertEquals(FilterChoice.lut("lut1", 1f), viewModel.photoGrade().filter)
        assertEquals(listOf(SavedLut("lut1", "teal", 1)), viewModel.uiState.value.looks.luts)
        viewModel.undo()
        assertNull(viewModel.photoGrade().filter)
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun refusedLutSaysWhy() = runTest {
        repository.put(photoProject())
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.FILTERS)

        viewModel.effects.test {
            looks.nextImport = LutImport.Refused(InvalidLutException.Reason.NOT_3D)
            viewModel.importLut("content://files/flat.cube", "flat.cube")
            assertEquals(EditorEffect.ShowMessage(EditorMessage.LutRefused(InvalidLutException.Reason.NOT_3D)), awaitItem())

            looks.nextImport = LutImport.Full
            viewModel.importLut("content://files/more.cube", "more.cube")
            assertEquals(EditorEffect.ShowMessage(EditorMessage.LutsFull), awaitItem())

            looks.nextImport = LutImport.Unreadable
            viewModel.importLut("content://files/gone.cube", "gone.cube")
            assertEquals(EditorEffect.ShowMessage(EditorMessage.LutUnreadable), awaitItem())

            viewModel.importLut("content://files/beach.jpg", "beach.jpg")
            assertEquals(EditorEffect.ShowMessage(EditorMessage.NotALut), awaitItem())
        }
        assertEquals(3, looks.imported.size, "a file not named .cube is not read")
        assertNull(viewModel.photoGrade().filter)
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun aLutWithoutAKnownName_isStillTried() = runTest {
        repository.put(photoProject())
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.FILTERS)

        viewModel.importLut("content://files/42", displayName = null)

        assertEquals(listOf("content://files/42"), looks.imported)
        assertEquals(FilterChoice.lut("lut1", 1f), viewModel.photoGrade().filter)
    }

    @Test
    fun savePresetUsesTheCurrentGrade() = runTest {
        repository.put(photoProject())
        val viewModel = viewModel()
        val grade = ColorGrade(adjustments = Adjustments(exposure = 0.3f), filter = FilterChoice.builtin("film", 0.6f))
        viewModel.setPhotoGrade(grade)
        viewModel.openTool(EditorTool.FILTERS)

        viewModel.savePreset("Golden")

        val preset = looks.presets.value.single()
        assertEquals("Golden", preset.name)
        assertEquals(grade, preset.grade)
        assertEquals(listOf(preset), viewModel.uiState.value.looks.presets)

        viewModel.renamePreset(preset.id, "Gold")
        assertEquals("Gold", viewModel.uiState.value.looks.presets.single().name)
        viewModel.deletePreset(preset.id)
        assertTrue(viewModel.uiState.value.looks.presets.isEmpty())
    }

    @Test
    fun aFullPresetLibrarySaysSo() = runTest {
        repository.put(photoProject())
        val viewModel = viewModel()
        viewModel.setPhotoGrade(ColorGrade(adjustments = Adjustments(exposure = 0.3f)))
        viewModel.openTool(EditorTool.FILTERS)
        repeat(100) { viewModel.savePreset("Look $it") }

        viewModel.effects.test {
            viewModel.savePreset("One more")
            assertEquals(EditorEffect.ShowMessage(EditorMessage.PresetsFull), awaitItem())
        }
        assertEquals(100, looks.presets.value.size)
    }

    @Test
    fun filtersForAClipCommitToThatClip() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.FILTERS)
        assertNull(viewModel.uiState.value.tool, "nothing is selected")
        viewModel.selectClip("c2")
        viewModel.openTool(EditorTool.FILTERS)
        assertEquals(EditorTool.FILTERS, viewModel.uiState.value.tool)

        viewModel.importLut("content://files/teal.cube", "Teal.CUBE")
        assertEquals(FilterChoice.lut("lut1", 1f), viewModel.clip("c2").clip.grade.filter)
        assertEquals(ColorGrade(), viewModel.clip("c1").clip.grade)

        viewModel.setClipGrade("c2", viewModel.clip("c2").clip.grade.copy(adjustments = Adjustments(contrast = 0.2f)))
        viewModel.savePreset("Clip look")
        assertEquals(viewModel.clip("c2").clip.grade, looks.presets.value.single().grade)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun theFiltersPanelShowsEachLookOnThePicture() = runTest {
        pictures.picture = { Bitmap.createBitmap(8, 6, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) } }
        repository.put(photoProject())
        val viewModel = viewModel()
        assertTrue(viewModel.uiState.value.looks.thumbnails.isEmpty())

        viewModel.openTool(EditorTool.FILTERS)
        assertEquals(
            setOf("none") + BuiltInLooks.names.map { "builtin:$it" },
            viewModel.uiState.value.looks.thumbnails.keys,
        )
        assertEquals(listOf("photo:${photo(1).uri}"), pictures.requests)

        viewModel.importLut("content://files/teal.cube", "teal.cube")
        viewModel.savePreset("Teal")
        val keys = viewModel.uiState.value.looks.thumbnails.keys
        assertTrue("lut:lut1" in keys && looks.presets.value.single().let { "preset:${it.id}" } in keys, "$keys")
        assertEquals(1, pictures.requests.size, "the picture is read once")

        viewModel.openTool(null)
        assertTrue(viewModel.uiState.value.looks.thumbnails.isEmpty())
    }

    @Test
    fun aClipShowsTheLooksOnItsFrameAtThePlayhead() = runTest {
        repository.put(threeClips(EditorState(playheadUs = 6_000_000, selectedClipId = "c2")))
        val viewModel = viewModel()

        viewModel.openTool(EditorTool.FILTERS)

        val c2 = viewModel.clip("c2")
        assertEquals(listOf("frame:${c2.asset.uri}@${6_000_000 - c2.clip.startUs + c2.clip.sourceStartUs}"), pictures.requests)
    }

    @Test
    fun aLookThatIsNotOnThisDeviceIsReported() = runTest {
        repository.put(photoProject())
        val viewModel = viewModel()
        viewModel.setPhotoGrade(ColorGrade(filter = FilterChoice.lut("gone")))
        viewModel.openTool(EditorTool.FILTERS)
        assertTrue(viewModel.uiState.value.looks.missingLook)

        viewModel.setPhotoGrade(ColorGrade(filter = FilterChoice.builtin("vivid")))
        assertFalse(viewModel.uiState.value.looks.missingLook)
    }

    @Test
    fun aPhotoProjectOpensAdjust_unlessItsPhotoIsOffline() = runTest {
        repository.put(photoProject())
        val viewModel = viewModel()

        viewModel.openTool(EditorTool.ADJUST)
        assertEquals(EditorTool.ADJUST, viewModel.uiState.value.tool)
        viewModel.openTool(null)
        access.unreadable += photo(1).uri
        // Coming back to the editor checks the media again.
        viewModel.onStop()
        viewModel.onStart()
        viewModel.openTool(EditorTool.ADJUST)
        assertNull(viewModel.uiState.value.tool)
    }

    @Test
    fun aPhotoProject_hasAPhotoPreview_releasedOnClose() = runTest {
        repository.put(photoProject())
        val viewModel = viewModel()

        val preview = photoPreviews.single()
        assertEquals(preview, viewModel.photoPreview.value)
        viewModel.close()

        assertTrue(preview.released)
        assertNull(viewModel.photoPreview.value)
    }

    @Test
    fun photoTransformIsOneUndoStep() = runTest {
        repository.put(photoProject())
        val viewModel = viewModel()
        val turned = ClipTransform(rotationDegrees = 90, flipHorizontal = true)

        viewModel.setPhotoTransform(turned)

        assertEquals(turned, viewModel.photoEdit().transform)
        assertTrue(viewModel.uiState.value.canUndo)
        viewModel.undo()
        assertEquals(ClipTransform(), viewModel.photoEdit().transform)
        assertFalse(viewModel.uiState.value.canUndo)
        viewModel.onStop()
        assertEquals(ClipTransform(), repository.stored("p1")!!.photo.transform)
    }

    @Test
    fun photoGradeIsOneUndoStep_andRedoes() = runTest {
        repository.put(photoProject())
        val viewModel = viewModel()
        val grade = ColorGrade(adjustments = Adjustments(contrast = 0.4f))

        viewModel.setPhotoGrade(grade)
        viewModel.setPhotoGrade(ColorGrade(adjustments = Adjustments(exposure = 9f)))
        viewModel.undo()

        assertEquals(ColorGrade(), viewModel.photoEdit().grade, "the invalid grade was no step")
        viewModel.redo()
        assertEquals(grade, viewModel.photoEdit().grade)
        assertFalse(viewModel.uiState.value.canRedo)
        viewModel.onStop()
        assertEquals(grade, repository.stored("p1")!!.photo.grade)
    }

    @Test
    fun undoRestoresThePhotoEdit() = runTest {
        repository.put(photoProject(layer("l1", 2), layer("l2", 3), extra = listOf(photo(2), photo(3))))
        val viewModel = viewModel()

        viewModel.selectLayer("l1")
        viewModel.updateLayer(layer("l1", 2).copy(opacity = 0.5f))
        viewModel.moveLayer("l1", 1)
        viewModel.removeLayer("l2")
        assertEquals(listOf("l1"), viewModel.photoEdit().layers.map { it.id })
        viewModel.onStop()
        assertEquals(listOf("a1", "a2"), repository.stored("p1")!!.assets.map { it.id })

        viewModel.onStart()
        viewModel.undo()
        assertEquals(listOf("l2", "l1"), viewModel.photoEdit().layers.map { it.id })
        viewModel.onStop()
        assertEquals(listOf("a1", "a2", "a3"), repository.stored("p1")!!.assets.map { it.id }, "its image is back")
        viewModel.onStart()
        viewModel.undo()
        assertEquals(listOf("l1", "l2"), viewModel.photoEdit().layers.map { it.id })
        assertEquals(0.5f, viewModel.photoEdit().layers.first().opacity)
        viewModel.undo()
        assertEquals(1f, viewModel.photoEdit().layers.first().opacity)
        assertEquals("l1", viewModel.uiState.value.photoEditor!!.selectedLayerId, "selection is not an edit")
    }

    @Test
    fun layersOpenOnlyWhileThePhotoCanBeOpened() = runTest {
        repository.put(photoProject(layer("l1", 2), extra = listOf(photo(2))))
        val viewModel = viewModel()

        viewModel.openTool(EditorTool.LAYERS)
        assertEquals(EditorTool.LAYERS, viewModel.uiState.value.tool)
        access.unreadable += photo(1).uri
        viewModel.onStop()
        viewModel.onStart()

        assertNull(viewModel.uiState.value.tool, "the panel closes with the photo gone")
        viewModel.openTool(EditorTool.LAYERS)
        assertNull(viewModel.uiState.value.tool)
    }

    @Test
    fun layerMoveIsOneUndoStep() = runTest {
        repository.put(photoProject(layer("l1", 2), extra = listOf(photo(2))))
        val viewModel = viewModel()
        val moved = layer("l1", 2).copy(centerX = 0.7f, centerY = 0.2f, width = 0.6f, rotationDegrees = 30f)

        viewModel.updateLayer(moved)
        assertEquals(moved, viewModel.photoEdit().layers.single())
        viewModel.undo()

        assertEquals(layer("l1", 2), viewModel.photoEdit().layers.single())
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun deletingALayerRemovesItsPhoto_unlessAnotherLayerShowsIt() = runTest {
        repository.put(photoProject(layer("l1", 2), layer("l2", 2), layer("l3", 3), extra = listOf(photo(2), photo(3))))
        val viewModel = viewModel()

        viewModel.removeLayer("l3")
        viewModel.removeLayer("l1")
        viewModel.onStop()

        val saved = repository.stored("p1")!!
        assertEquals(listOf("l2"), saved.photo.layers.map { it.id })
        assertEquals(listOf("a1", "a2"), saved.assets.map { it.id })
    }

    @Test
    fun layersAddedFromTheGalleryArriveSelected() = runTest {
        repository.put(photoProject(layer("l1", 2), extra = listOf(photo(2))))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.LAYERS)
        var next = 0

        viewModel.onAddLayers()
        repository.activeSession("p1")!!.edit {
            it.addImageLayers(listOf(photo(3), photo(4)), newId = { "n${++next}" }, nowMillis = 2)
        }
        viewModel.onMediaAdded(skipped = 0)

        assertEquals("n2", viewModel.uiState.value.photoEditor!!.selectedLayerId, "the top new layer")
        assertEquals(EditorTool.LAYERS, viewModel.uiState.value.tool)
        // Back from replacing a missing picture: no layer was asked for, so the pick stays.
        viewModel.selectLayer("l1")
        viewModel.onMediaAdded(skipped = 0)
        assertEquals("l1", viewModel.uiState.value.photoEditor!!.selectedLayerId)
        viewModel.undo()
        assertEquals(listOf("l1"), viewModel.photoEdit().layers.map { it.id }, "adding them is one step")
    }

    @Test
    fun aGalleryThatAddedNoLayerPicksNone() = runTest {
        repository.put(photoProject(layer("l1", 2), extra = listOf(photo(2))))
        val viewModel = viewModel()

        viewModel.onAddLayers()
        viewModel.onMediaAdded(skipped = 1)

        assertNull(viewModel.uiState.value.photoEditor!!.selectedLayerId, "l1 was there before")
    }

    @Test
    fun selectingALayerThatIsGone_clearsTheSelection() = runTest {
        repository.put(photoProject(layer("l1", 2), extra = listOf(photo(2))))
        val viewModel = viewModel()

        viewModel.selectLayer("nope")
        assertNull(viewModel.uiState.value.photoEditor!!.selectedLayerId)
        viewModel.selectLayer("l1")
        viewModel.removeLayer("l1")
        assertNull(viewModel.uiState.value.photoEditor!!.selectedLayerId)
    }

    @Test
    fun coverIsRenderedOnStopOnlyAfterAnEdit() = runTest {
        repository.put(photoProject())
        val viewModel = viewModel()

        viewModel.onStop()
        assertEquals(0, covers.size, "nothing changed")

        viewModel.onStart()
        val grade = ColorGrade(adjustments = Adjustments(saturation = -1f))
        viewModel.setPhotoGrade(grade)
        viewModel.onStop()
        assertEquals(1, covers.size)
        assertEquals(grade, covers.single().grade)
        assertContentEquals(coverJpeg, repository.thumbnails["p1"])

        viewModel.onStart()
        viewModel.onStop()
        assertEquals(1, covers.size, "nothing changed since the last cover")
    }

    @Test
    fun aCoverThatCannotBeRendered_keepsTheOldOne() = runTest {
        repository.put(photoProject())
        coverJpeg = null
        val viewModel = viewModel()

        viewModel.setPhotoGrade(ColorGrade(adjustments = Adjustments(saturation = -1f)))
        viewModel.onStop()

        assertEquals(1, covers.size)
        assertNull(repository.thumbnails["p1"])
    }

    @Test
    fun photoSpecFollowsTheDocument() = runTest {
        repository.put(photoProject(layer("l1", 2), extra = listOf(photo(2))))
        val viewModel = viewModel()
        assertEquals(PhotoSpec.of(repository.stored("p1")!!), viewModel.uiState.value.photoEditor!!.spec)

        viewModel.setPhotoTransform(ClipTransform(rotationDegrees = 180))
        viewModel.onStop()

        val spec = viewModel.uiState.value.photoEditor!!.spec!!
        assertEquals(PhotoSpec.of(repository.stored("p1")!!), spec)
        assertEquals(180, spec.transform.rotationDegrees)
        assertEquals(listOf("l1"), spec.layers.map { it.layer.id })
    }

    @Test
    fun anOfflinePhoto_hasNoSpec_andCannotBeCropped() = runTest {
        access.unreadable += photo(1).uri
        repository.put(photoProject())
        val viewModel = viewModel()

        assertNull(viewModel.uiState.value.photoEditor!!.spec)
        viewModel.openTool(EditorTool.CROP)
        assertNull(viewModel.uiState.value.tool)
        viewModel.openTool(EditorTool.INFO)
        assertEquals(EditorTool.INFO, viewModel.uiState.value.tool)
    }

    @Test
    fun photoToolsOpenWithoutAClip() = runTest {
        repository.put(photoProject())
        val viewModel = viewModel()

        viewModel.openTool(EditorTool.CROP)
        assertEquals(EditorTool.CROP, viewModel.uiState.value.tool)
        viewModel.openTool(EditorTool.SPEED)
        assertEquals(EditorTool.CROP, viewModel.uiState.value.tool, "a video tool does not open")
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

    @Test
    fun startTool_trimSelectsTheFirstClip() = runTest {
        repository.put(threeClips())

        val viewModel = viewModel(EditorRoute("p1", startTool = EditorStartTool.TRIM))

        assertEquals("c1", viewModel.uiState.value.selectedClipId)
        assertNull(viewModel.uiState.value.tool)
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun startTool_speedAlsoOpensTheSpeedPanel_once() = runTest {
        repository.put(threeClips())
        val savedState = SavedStateHandle()
        val route = EditorRoute("p1", startTool = EditorStartTool.SPEED)

        val viewModel = viewModel(route, savedState)
        assertEquals("c1", viewModel.uiState.value.selectedClipId)
        assertEquals(EditorTool.SPEED, viewModel.uiState.value.tool)
        viewModel.openTool(null)
        viewModel.selectClip("c3")
        viewModel.onStop()

        // Sent to the background, then recreated after the process was ended: the person's own
        // choices stand.
        val again = viewModel(route, savedState)
        assertEquals("c3", again.uiState.value.selectedClipId)
        assertNull(again.uiState.value.tool)
    }

    @Test
    fun split_cutsTheSelectedClipAtThePlayhead() = runTest {
        repository.put(threeClips(EditorState(playheadUs = 2_000_000, selectedClipId = "c1")))
        val viewModel = viewModel()
        assertTrue(viewModel.uiState.value.canSplit)

        viewModel.split()

        assertEquals(listOf("c1", "n1", "c2", "c3"), viewModel.clipIds())
        assertEquals(listOf(2_000_000L, 3_000_000L), viewModel.uiState.value.clips.take(2).map { it.durationUs })
        assertEquals("n1", viewModel.uiState.value.selectedClipId)
        assertEquals(listOf("c1", "n1", "c2", "c3"), player.compositions.last()!!.clipIds())
    }

    @Test
    fun split_withoutSelection_cutsTheClipUnderThePlayhead() = runTest {
        repository.put(threeClips(EditorState(playheadUs = 6_000_000)))
        val viewModel = viewModel()

        viewModel.split()

        assertEquals(listOf("c1", "c2", "n1", "c3"), viewModel.clipIds())
        assertEquals(listOf(1_000_000L, 2_000_000L), viewModel.uiState.value.clips.subList(1, 3).map { it.durationUs })
    }

    @Test
    fun canSplit_isFalseNearAnEdge() = runTest {
        repository.put(threeClips(EditorState(playheadUs = 5_050_000)))
        val viewModel = viewModel()

        assertFalse(viewModel.uiState.value.canSplit)
        viewModel.split()
        assertEquals(3, viewModel.uiState.value.clips.size)

        viewModel.seekTo(5_100_000)
        assertTrue(viewModel.uiState.value.canSplit)
        viewModel.seekTo(10_000_000)
        assertFalse(viewModel.uiState.value.canSplit)
    }

    @Test
    fun undoAndRedo_walkThroughEdits() = runTest {
        repository.put(threeClips(EditorState(playheadUs = 2_000_000)))
        val viewModel = viewModel()
        assertFalse(viewModel.uiState.value.canUndo)

        viewModel.split()
        viewModel.setSpeed("c2", 2f)
        viewModel.undo()
        assertEquals(1f, viewModel.clip("c2").clip.speed)
        assertEquals(4, viewModel.uiState.value.clips.size)
        viewModel.undo()
        assertEquals(listOf("c1", "c2", "c3"), viewModel.clipIds())
        assertFalse(viewModel.uiState.value.canUndo)
        assertTrue(viewModel.uiState.value.canRedo)

        viewModel.redo()
        viewModel.redo()
        viewModel.onStop()

        assertEquals(listOf("c1", "n1", "c2", "c3"), viewModel.clipIds())
        assertEquals(2f, viewModel.clip("c2").clip.speed)
        assertFalse(viewModel.uiState.value.canRedo)
        assertEquals(2f, repository.stored("p1")!!.timeline.clips.single { it.id == "c2" }.speed)
    }

    @Test
    fun aNewEditClearsRedo() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()

        viewModel.setSpeed("c1", 2f)
        viewModel.undo()
        assertTrue(viewModel.uiState.value.canRedo)
        viewModel.setSpeed("c2", 0.5f)

        assertFalse(viewModel.uiState.value.canRedo)
    }

    @Test
    fun trim_isOneUndoStep() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()

        viewModel.trim("c1", TrimEdge.END, -2_000_000)

        assertEquals(3_000_000L, viewModel.clip("c1").durationUs)
        assertEquals(listOf(0L, 3_000_000L, 6_000_000L), viewModel.uiState.value.clips.map { it.startUs })
        viewModel.undo()
        assertEquals(5_000_000L, viewModel.clip("c1").durationUs)
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun speedAndVolume_applyToTheClip() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()

        viewModel.setSpeed("c1", 2f)
        viewModel.setVolume("c1", 0.5f)

        val clip = viewModel.clip("c1")
        assertEquals(2f to 0.5f, clip.clip.speed to clip.clip.volume)
        assertEquals(2_500_000L, clip.durationUs)
        val item = player.compositions.last()!!.sequences.single().editedMediaItems.first()
        assertEquals(2f, item.speedParameters.speedProvider.getSpeed(0))
        assertEquals(1, item.effects.audioProcessors.size)
    }

    @Test
    fun speedOnAPhoto_isIgnored() = runTest {
        repository.put(project(video(1, seconds = 5), photo(2)))
        val viewModel = viewModel()

        viewModel.setSpeed("c2", 2f)
        viewModel.setVolume("c2", 0.5f)
        assertEquals(1f to 1f, viewModel.clip("c2").clip.let { it.speed to it.volume })
        assertFalse(viewModel.uiState.value.canUndo)

        viewModel.selectClip("c2")
        viewModel.openTool(EditorTool.SPEED)
        assertNull(viewModel.uiState.value.tool)
        viewModel.openTool(EditorTool.VOLUME)
        assertNull(viewModel.uiState.value.tool)
        viewModel.openTool(EditorTool.DURATION)
        assertEquals(EditorTool.DURATION, viewModel.uiState.value.tool)
    }

    @Test
    fun undoThatRemovesTheEditedClipClosesItsPanel() = runTest {
        repository.put(threeClips(EditorState(selectedClipId = "c1")))
        val viewModel = viewModel()
        viewModel.duplicate("c1")
        assertEquals("n1", viewModel.uiState.value.selectedClipId)
        viewModel.openTool(EditorTool.SPEED)
        assertEquals(EditorTool.SPEED, viewModel.uiState.value.tool)

        viewModel.undo()

        assertNull(viewModel.uiState.value.tool)
        assertEquals(listOf("c1", "c2", "c3"), viewModel.clipIds())
        // What a panel that was still open would send changes nothing.
        viewModel.setSpeed("n1", 2f)
        assertEquals(listOf(1f, 1f, 1f), viewModel.uiState.value.clips.map { it.clip.speed })
        assertTrue(viewModel.uiState.value.canRedo)
    }

    @Test
    fun openingCrop_pausesPlayback_otherPanelsDoNot() = runTest {
        repository.put(threeClips(EditorState(selectedClipId = "c1")))
        val viewModel = viewModel()
        viewModel.togglePlay()

        viewModel.openTool(EditorTool.SPEED)
        assertTrue(viewModel.uiState.value.preview.isPlaying)
        viewModel.openTool(EditorTool.CROP)

        assertEquals(EditorTool.CROP, viewModel.uiState.value.tool)
        // Crop is edited on a still frame that covers the preview.
        assertFalse(viewModel.uiState.value.preview.isPlaying)
    }

    @Test
    fun selectingAnotherClip_closesThePanel() = runTest {
        repository.put(threeClips(EditorState(selectedClipId = "c1")))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.VOLUME)

        viewModel.selectClip("c2")

        assertNull(viewModel.uiState.value.tool)
        viewModel.openTool(EditorTool.RATIO)
        viewModel.selectClip(null)
        assertEquals(EditorTool.RATIO, viewModel.uiState.value.tool)
    }

    @Test
    fun stepFrame_movesOneFrameAtTheProjectRate() = runTest {
        repository.put(threeClips(EditorState(playheadUs = 1_000_000)))
        val viewModel = viewModel()
        viewModel.togglePlay()

        viewModel.stepFrame(+1)
        assertFalse(viewModel.uiState.value.preview.isPlaying)
        assertEquals(1_033_333L, viewModel.uiState.value.playheadUs)
        assertEquals(1_033_333L, player.seeks.last())

        viewModel.stepFrame(-1)
        viewModel.stepFrame(-1)
        assertEquals(966_667L, viewModel.uiState.value.playheadUs)

        // The player reports whole milliseconds; that does not pull the playhead off the frame.
        player.state.value = player.state.value.copy(positionUs = 966_000)
        assertEquals(966_667L, viewModel.uiState.value.playheadUs)
    }

    @Test
    fun goTo_seeksToTheParsedFrame() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()

        assertTrue(viewModel.goTo("00:02:15"))
        assertEquals(2_500_000L, viewModel.uiState.value.playheadUs)
        assertEquals(2_500_000L, player.seeks.last())

        val seeks = player.seeks.size
        assertFalse(viewModel.goTo("00:01:30"))
        assertFalse(viewModel.goTo("soon"))
        assertEquals(seeks, player.seeks.size)

        assertTrue(viewModel.goTo("99:00"))
        assertEquals(10_000_000L, viewModel.uiState.value.playheadUs)
    }

    @Test
    fun rapidEdits_leaveThePreviewOnTheLatestDocument() = runTest {
        repository.put(threeClips(EditorState(playheadUs = 2_000_000)))
        val viewModel = viewModel()

        viewModel.split()
        viewModel.undo()
        viewModel.redo()
        viewModel.setSpeed("c3", 2f)
        viewModel.undo()
        viewModel.duplicate("c2")

        val latest = viewModel.clipIds()
        assertEquals(listOf("c1", "n1", "c2", "n2", "c3"), latest)
        assertEquals(latest, player.compositions.last()!!.clipIds())
        val speeds = player.compositions.last()!!.sequences.single().editedMediaItems
            .map { it.speedParameters.speedProvider.getSpeed(0) }
        assertEquals(List(5) { 1f }, speeds)
    }

    @Test
    fun duplicateAndMove_reorderTheTimeline() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()

        viewModel.duplicate("c3")
        assertEquals(listOf("c1", "c2", "c3", "n1"), viewModel.clipIds())
        assertEquals("n1", viewModel.uiState.value.selectedClipId)

        viewModel.move("n1", 0)
        assertEquals(listOf("n1", "c1", "c2", "c3"), viewModel.clipIds())
        assertEquals(listOf(0L, 2_000_000L, 7_000_000L, 10_000_000L), viewModel.uiState.value.clips.map { it.startUs })
        assertEquals(12_000_000L, viewModel.uiState.value.durationUs)
    }

    @Test
    fun photoDurationAndRatio_areEdits() = runTest {
        repository.put(project(video(1, seconds = 5), photo(2)))
        val viewModel = viewModel()
        assertEquals(AppSettings().photoDurationUs, viewModel.uiState.value.defaultPhotoDurationUs)

        viewModel.setPhotoDuration("c2", 5_000_000)
        viewModel.setPhotoDuration("c1", 1_000_000)
        viewModel.setAspect(AspectRatio.Square)

        assertEquals(listOf(5_000_000L, 5_000_000L), viewModel.uiState.value.clips.map { it.durationUs })
        assertEquals(AspectRatio.Square, viewModel.uiState.value.aspect)
        viewModel.undo()
        viewModel.undo()
        assertEquals(3_000_000L, viewModel.clip("c2").durationUs)
        assertEquals(AspectRatio.Portrait9x16, viewModel.uiState.value.aspect)
    }

    @Test
    fun zoom_isSavedWithTheProject() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()

        viewModel.setTimelineZoom(48f)
        viewModel.onStop()

        assertEquals(48f, viewModel.uiState.value.timelineDpPerSecond)
        assertEquals(48f, repository.stored("p1")!!.editorState.timelineDpPerSecond)
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun restoringAVersion_clearsHistory() = runTest {
        repository.put(threeClips())
        val info = SnapshotInfo("0000000000001-autosave.json", createdAtMillis = 1, reason = "autosave", sizeBytes = 10)
        repository.snapshots["p1"] = mutableListOf(info to project(video(1, seconds = 5), name = "First cut"))
        val viewModel = viewModel()
        viewModel.setSpeed("c1", 2f)
        viewModel.setSpeed("c2", 2f)
        viewModel.undo()

        viewModel.restoreVersion(info.fileName)

        assertEquals(listOf("c1"), viewModel.clipIds())
        assertFalse(viewModel.uiState.value.canUndo)
        assertFalse(viewModel.uiState.value.canRedo)
    }

    @Test
    fun mediaAddedFromTheGallery_canBeUndone() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()

        repository.activeSession("p1")!!.edit {
            it.appendAssets(listOf(video(4, seconds = 4)), photoDurationUs = 3_000_000, newId = { "c4" }, nowMillis = 2)
        }
        assertEquals(listOf("c1", "c2", "c3", "c4"), viewModel.clipIds())
        assertTrue(viewModel.uiState.value.canUndo)

        viewModel.undo()

        assertEquals(listOf("c1", "c2", "c3"), viewModel.clipIds())
        assertEquals(3, repository.activeSession("p1")!!.document.value.assets.size)
    }

    @Test
    fun scrubbing_pausesAndIgnoresThePlayerUntilItEnds() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        viewModel.togglePlay()

        viewModel.scrubTo(4_000_000)
        assertFalse(viewModel.uiState.value.preview.isPlaying)
        assertEquals(4_000_000L, viewModel.uiState.value.playheadUs)
        assertEquals(4_000_000L, player.seeks.last())

        // A report the player sent before it caught up.
        player.state.value = player.state.value.copy(positionUs = 1_000_000)
        assertEquals(4_000_000L, viewModel.uiState.value.playheadUs)

        viewModel.endScrub()
        player.state.value = player.state.value.copy(positionUs = 4_500_000)
        assertEquals(4_500_000L, viewModel.uiState.value.playheadUs)
    }

    @Test
    fun playheadAndPlayerShareTimeWithOfflineClips() = runTest {
        access.unreadable += videoUri(2)
        repository.put(threeClips())
        val viewModel = viewModel()

        viewModel.seekTo(8_500_000)
        assertEquals(8_500_000L, player.seeks.last())
        assertEquals(8_500_000L, viewModel.uiState.value.playheadUs)

        // Playing on moves the playhead with the player, through the offline clip's gap too.
        player.state.value = player.state.value.copy(positionUs = 6_000_000)
        assertEquals(6_000_000L, viewModel.uiState.value.playheadUs)

        viewModel.seekTo(6_500_000)
        assertEquals(6_500_000L, player.seeks.last())
        assertEquals(6_500_000L, viewModel.uiState.value.playheadUs)
        assertEquals(10_000_000L, viewModel.uiState.value.durationUs)
    }

    @Test
    fun offlineClips_offerNoEditingTools() = runTest {
        access.unreadable += videoUri(2)
        repository.put(threeClips(EditorState(selectedClipId = "c2")))
        val viewModel = viewModel()

        EditorTool.entries.filter { it != EditorTool.RATIO }.forEach { tool ->
            viewModel.openTool(tool)
            assertNull(viewModel.uiState.value.tool, tool.name)
        }
    }

    @Test
    fun lanesFollowTheDocumentInScreenOrder() = runTest {
        repository.put(layered())
        val viewModel = viewModel()

        val lanes = viewModel.uiState.value.lanes
        assertEquals(listOf("cc", "t1", "v1", "main", "s1"), lanes.map { it.trackId })
        assertEquals(
            listOf(TrackKind.CAPTIONS, TrackKind.TEXT, TrackKind.OVERLAY, TrackKind.MAIN, TrackKind.AUDIO),
            lanes.map { it.kind },
        )
        // The main lane holds the main track's clips, named after their files.
        val main = lanes.single { it.kind == TrackKind.MAIN }.items
        assertEquals(listOf("c1", "c2", "c3"), main.map { it.id })
        assertEquals("VID_1", main.first().label)
        val song = lanes.single { it.trackId == "s1" }.items.single()
        assertEquals("m1", song.id)
        assertEquals("s1", song.trackId)
        assertEquals(1_000_000L to 4_000_000L, song.startUs to song.durationUs)
        assertEquals("Song", song.label)
        assertEquals("s10", song.asset?.id)
        assertEquals(TrimRange(1_000_000, 5_000_000), song.trim)
        assertFalse(song.offline)
        val title = lanes.single { it.trackId == "t1" }.items.single()
        assertEquals("Hello", title.label)
        assertEquals("x1", title.text?.id)
        assertNull(title.clip)
        assertEquals("Hi", lanes.single { it.trackId == "cc" }.items.single().label)
    }

    @Test
    fun selectingAnAudioClipGivesALaneSelection() = runTest {
        repository.put(layered())
        val viewModel = viewModel()

        viewModel.selectClip("m1")

        assertEquals("m1", assertIs<Selection.LaneClip>(viewModel.uiState.value.selection).item.id)
        assertEquals("m1", viewModel.uiState.value.selectedClipId)
        // Main-clip tools are not offered for it.
        assertNull(viewModel.uiState.value.selectedClip)

        viewModel.selectClip("x1")
        assertEquals("x1", assertIs<Selection.Text>(viewModel.uiState.value.selection).item.id)
        viewModel.selectClip("q1")
        assertEquals("q1", assertIs<Selection.Caption>(viewModel.uiState.value.selection).item.id)
        viewModel.selectClip("o1")
        assertEquals("o1", assertIs<Selection.LaneClip>(viewModel.uiState.value.selection).item.id)
        viewModel.selectClip("c2")
        assertEquals("c2", assertIs<Selection.MainClip>(viewModel.uiState.value.selection).clip.id)
        viewModel.selectClip("nothing")
        assertEquals("c2", viewModel.uiState.value.selectedClipId)
        viewModel.selectClip(null)
        assertNull(viewModel.uiState.value.selection)
    }

    @Test
    fun splitActsOnTheSelectedLaneItem() = runTest {
        repository.put(layered(EditorState(playheadUs = 3_000_000, selectedClipId = "m1")))
        val viewModel = viewModel()
        assertTrue(viewModel.uiState.value.canSplit)

        viewModel.split()

        val sound = viewModel.uiState.value.lanes.single { it.trackId == "s1" }.items
        assertEquals(listOf("m1", "n1"), sound.map { it.id })
        assertEquals(listOf(1_000_000L, 3_000_000L), sound.map { it.startUs })
        assertEquals("n1", viewModel.uiState.value.selectedClipId)
        assertEquals(listOf("c1", "c2", "c3"), viewModel.clipIds())

        // A title at 1 s: the second part says the same.
        viewModel.selectClip("x1")
        viewModel.seekTo(1_000_000)
        viewModel.split()

        val titles = viewModel.uiState.value.lanes.single { it.trackId == "t1" }.items
        assertEquals(listOf("x1", "n2"), titles.map { it.id })
        assertEquals(listOf("Hello", "Hello"), titles.map { it.label })
    }

    @Test
    fun splitWithNothingSelectedSkipsTransitionOverlaps() = runTest {
        // c1 (0–5 s) and c2 (4–7 s) are joined by a 1 s dissolve, so both play at 4–5 s.
        val joined = threeClips(EditorState(playheadUs = 4_500_000))
            .setTransition("c2", Transition(TransitionKind.DISSOLVE, 1_000_000), nowMillis = 2)
        repository.put(joined)
        val viewModel = viewModel()
        assertNull(viewModel.uiState.value.selection)
        assertFalse(viewModel.uiState.value.canSplit)

        viewModel.split()
        assertEquals(listOf("c1", "c2", "c3"), viewModel.clipIds())

        // Past the dissolve c2 plays alone, and Split cuts it.
        viewModel.seekTo(5_500_000)
        assertTrue(viewModel.uiState.value.canSplit)
        viewModel.split()
        assertEquals(listOf("c1", "c2", "n1", "c3"), viewModel.clipIds())
    }

    @Test
    fun waveformsLoadForAudioLanes() = runTest {
        val peaks = Waveform(byteArrayOf(10, 20, 30))
        waveforms.waveforms["s10"] = peaks
        repository.put(layered())
        val viewModel = viewModel()

        assertSame(peaks, viewModel.uiState.value.waveforms["s10"])
        // Only sound lanes draw waveforms: the main track's and the overlay's videos are not read.
        assertEquals(listOf("s10"), waveforms.requested)
    }

    @Test
    fun anOfflineSongHasNoWaveformUntilItCanBeRead() = runTest {
        access.unreadable += songUri(10)
        repository.put(layered())
        val viewModel = viewModel()

        assertTrue(viewModel.uiState.value.lanes.single { it.trackId == "s1" }.items.single().offline)
        assertTrue(waveforms.requested.isEmpty())
    }

    @Test
    fun setTrackOffIsOneUndoStepAndRebuildsThePreview() = runTest {
        repository.put(threeClips().addAudio(song(10, seconds = 4), atUs = 0, newId = "m1", newTrackId = { "s1" }, nowMillis = 2))
        val viewModel = viewModel()
        // The main track and the sound lane.
        assertEquals(2, player.compositions.last()!!.sequences.size)

        viewModel.setTrackOff("s1", true)

        assertTrue(viewModel.uiState.value.lanes.single { it.trackId == "s1" }.off)
        assertEquals(1, player.compositions.last()!!.sequences.size)
        assertTrue(viewModel.uiState.value.canUndo)

        viewModel.undo()

        assertFalse(viewModel.uiState.value.lanes.single { it.trackId == "s1" }.off)
        assertEquals(2, player.compositions.last()!!.sequences.size)
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun duplicateAndRemoveActOnLaneItems() = runTest {
        repository.put(layered())
        val viewModel = viewModel()

        viewModel.duplicate("m1")

        val sound = viewModel.uiState.value.lanes.single { it.trackId == "s1" }.items
        assertEquals(listOf("m1", "n1"), sound.map { it.id })
        assertEquals(5_000_000L, sound[1].startUs)
        assertEquals("n1", viewModel.uiState.value.selectedClipId)

        viewModel.removeClip("x1")

        assertTrue(viewModel.uiState.value.lanes.none { it.trackId == "t1" })
        assertEquals(listOf("c1", "c2", "c3"), viewModel.clipIds())
    }

    @Test
    fun movingALaneItemIsOneUndoStep() = runTest {
        repository.put(layered())
        val viewModel = viewModel()

        viewModel.moveItem("m1", startUs = 6_000_000, trackId = null)

        assertEquals(6_000_000L, viewModel.uiState.value.lanes.single { it.trackId == "s1" }.items.single().startUs)
        viewModel.undo()
        assertEquals(1_000_000L, viewModel.uiState.value.lanes.single { it.trackId == "s1" }.items.single().startUs)
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun trimmingALaneItemStaysWithinItsSource() = runTest {
        repository.put(layered())
        val viewModel = viewModel()

        // The song plays whole from 1 s: its end cannot grow, its start can move in.
        viewModel.trimItem("m1", TrimEdge.END, deltaUs = 2_000_000)
        viewModel.trimItem("m1", TrimEdge.START, deltaUs = 500_000)

        val song = viewModel.uiState.value.lanes.single { it.trackId == "s1" }.items.single()
        assertEquals(1_500_000L, song.startUs)
        assertEquals(3_500_000L, song.durationUs)
        viewModel.undo()
        assertFalse(viewModel.uiState.value.canUndo)
    }

    private fun videoUri(n: Int) = "content://media/external/video/media/$n"

    private fun songUri(n: Int) = "content://media/external/audio/media/$n"

    private fun song(n: Int, seconds: Int) = MediaAsset(
        id = "s$n",
        uri = songUri(n),
        kind = MediaKind.AUDIO,
        displayName = "Song.mp3",
        mimeType = "audio/mpeg",
        durationUs = seconds * 1_000_000L,
        hasAudio = true,
    )

    /**
     * Three clips (10 s) under a caption, a title and an overlay, with a 4 s song from 1 s:
     * lanes cc, t1, v1, main and s1 from the top.
     */
    private fun layered(editorState: EditorState = EditorState()) = threeClips(editorState)
        .addAudio(song(10, seconds = 4), atUs = 1_000_000, newId = "m1", newTrackId = { "s1" }, nowMillis = 2)
        .addText(TextClip("x1", startUs = 0, durationUs = 2_000_000, text = "Hello"), newTrackId = { "t1" }, nowMillis = 2)
        .addCaption(0, newId = "q1", text = "Hi", newTrackId = { "cc" }, nowMillis = 2)
        .placeClip(TrackKind.OVERLAY, Clip("o1", "a2", startUs = 0, sourceStartUs = 0, sourceEndUs = 1_000_000), newTrackId = { "v1" }, nowMillis = 2)

    private fun video(n: Int, seconds: Int) = MediaAsset(
        id = "a$n",
        uri = videoUri(n),
        kind = MediaKind.VIDEO,
        displayName = "VID_$n.mp4",
        mimeType = "video/mp4",
        durationUs = seconds * 1_000_000L,
        width = 1920,
        height = 1080,
        hasAudio = true,
    )

    private fun photo(n: Int) = MediaAsset(
        id = "a$n",
        uri = "content://media/external/images/media/$n",
        kind = MediaKind.IMAGE,
        displayName = "IMG_$n.jpg",
        width = 4000,
        height = 3000,
    )

    private fun layer(id: String, asset: Int) = ImageLayer(id = id, assetId = "a$asset")

    private fun photoProject(vararg layers: ImageLayer, extra: List<MediaAsset> = emptyList()) =
        document(ProjectType.PHOTO).copy(assets = listOf(photo(1)) + extra, photo = PhotoEdit(layers = layers.toList()))

    private fun EditorViewModel.photoEdit(): PhotoEdit = uiState.value.photoEditor!!.edit

    private fun EditorViewModel.photoGrade(): ColorGrade = uiState.value.photoEditor!!.edit.grade

    private fun EditorViewModel.clip(id: String): ClipUi = uiState.value.clips.single { it.id == id }

    private fun EditorViewModel.clipIds(): List<String> = uiState.value.clips.map { it.id }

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

    /** The main track's clips the preview plays; gaps have no media. */
    private fun Composition.clipIds(): List<String> =
        sequences.first().editedMediaItems.filter { it.mediaItem.localConfiguration != null }.map { it.mediaItem.mediaId }

    private fun Composition.gradeEffectsOf(clipId: String): Int = sequences.single().editedMediaItems
        .single { it.mediaItem.mediaId == clipId }
        .effects.videoEffects.count { it is ColorGradeEffect }
}
