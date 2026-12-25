package com.frameflow.studio.feature.editor.overlay

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.frameflow.studio.core.ai.engine.AiFailure
import com.frameflow.studio.core.ai.engine.CutoutResult
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.EditorState
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.OwnedMedia
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.addOverlay
import com.frameflow.studio.core.model.setItemPlacement
import com.frameflow.studio.core.model.withEditorState
import com.frameflow.studio.core.testing.FakeSubjectCutter
import com.frameflow.studio.feature.editor.EditorEffect
import com.frameflow.studio.feature.editor.EditorMessage
import com.frameflow.studio.feature.editor.EditorTestRig
import com.frameflow.studio.feature.editor.work.EditorWork
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith

/** Cut out for a photo overlay in the video editor's view model. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class OverlayCutoutViewModelTest : EditorTestRig() {
    private val picture = MediaAsset("i20", "content://media/external/images/media/20", MediaKind.IMAGE, "IMG_20.jpg", width = 1600, height = 900)
    private val placed = LayerPlacement(centerX = 0.3f, centerY = 0.7f, scale = 0.4f, rotationDegrees = 15f)

    /** Clips c1, c2 and c3 (10 s), with photo overlay o1 over them from 2 s, placed and selected. */
    private fun withPhotoOverlay(overlay: MediaAsset = picture): ProjectDocument =
        threeClips().addOverlay(overlay, atUs = 2_000_000, newId = "o1", newTrackId = { "ov1" }, nowMillis = 1)
            .setItemPlacement("o1", placed, timeUs = 3_000_000, nowMillis = 1)
            .withEditorState(EditorState(playheadUs = 3_000_000, selectedClipId = "o1"))

    private fun current(): ProjectDocument = repository.activeSession("p1")!!.document.value

    private fun overlay(): Clip = current().timeline.tracks.filter { it.kind == TrackKind.OVERLAY }.flatMap { it.clips }.single { it.id == "o1" }

    @Test
    fun cutOutSwapsTheOverlaysPicture() = runTest {
        repository.put(withPhotoOverlay())
        val viewModel = viewModel()
        val before = overlay()
        assertEquals(placed, before.placement)

        viewModel.cutOutOverlay("o1")

        assertEquals(listOf("cutOut:i20"), cutter.requests)
        assertNull(viewModel.uiState.value.work)
        assertEquals(before.copy(assetId = "cut-i20"), overlay(), "the overlay keeps its time, place, size and turn")
        assertEquals(FakeSubjectCutter.cutOutOf(picture).uri, current().asset("cut-i20")!!.uri)
        assertNull(current().asset("i20"), "the photo leaves with nothing using it")
        assertEquals("o1", viewModel.uiState.value.selectedClipId, "still selected")

        viewModel.undo()

        assertEquals(before, overlay(), "one step")
        assertNotNull(current().asset("i20"))
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun noSubjectChangesNothing() = runTest {
        repository.put(withPhotoOverlay())
        cutter.cutOutResult = CutoutResult.NoSubject
        val viewModel = viewModel()
        val before = overlay()

        viewModel.effects.test {
            viewModel.cutOutOverlay("o1")
            assertEquals(EditorEffect.ShowMessage(EditorMessage.NoSubject), awaitItem())
        }

        assertEquals(before, overlay())
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun aFailureSaysWhyAndChangesNothing() = runTest {
        repository.put(withPhotoOverlay())
        cutter.cutOutResult = CutoutResult.Failed(AiFailure.NO_SPACE)
        val viewModel = viewModel()
        val before = overlay()

        viewModel.effects.test {
            viewModel.cutOutOverlay("o1")
            assertEquals(EditorEffect.ShowMessage(EditorMessage.AiFailed(AiFailure.NO_SPACE)), awaitItem())
        }

        assertEquals(before, overlay())
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun aCancelledCutOutChangesNothing() = runTest {
        repository.put(withPhotoOverlay())
        cutter.gate = CompletableDeferred()
        val viewModel = viewModel()
        val before = overlay()
        viewModel.cutOutOverlay("o1")
        assertIs<EditorWork.FindingSubject>(viewModel.uiState.value.work)

        viewModel.cancelWork()

        assertNull(viewModel.uiState.value.work)
        assertEquals(before, overlay())
        assertNull(current().asset("cut-i20"))
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun onlyAPhotoOfThePersonsIsCutOut() = runTest {
        val sticker = MediaAsset("art-sticker-heart", OwnedMedia.stickerUri("heart"), MediaKind.IMAGE, "Heart", width = 1024, height = 1024)
        repository.put(withPhotoOverlay(sticker))
        val viewModel = viewModel()

        viewModel.cutOutOverlay("o1")
        viewModel.cutOutOverlay("c1")

        assertTrue(cutter.requests.isEmpty(), "a sticker has nothing behind it, and a main clip is not an overlay: ${cutter.requests}")
        assertNull(viewModel.uiState.value.work)
        assertFalse(viewModel.uiState.value.canUndo)
    }
}
