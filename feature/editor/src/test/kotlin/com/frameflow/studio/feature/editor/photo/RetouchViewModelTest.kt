package com.frameflow.studio.feature.editor.photo

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.frameflow.studio.core.ai.engine.AiFailure
import com.frameflow.studio.core.ai.engine.AiProgress
import com.frameflow.studio.core.ai.engine.FacesResult
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.PhotoEdit
import com.frameflow.studio.core.model.PhotoRetouch
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.testing.testFace
import com.frameflow.studio.feature.editor.EditorEffect
import com.frameflow.studio.feature.editor.EditorMessage
import com.frameflow.studio.feature.editor.EditorTestRig
import com.frameflow.studio.feature.editor.EditorTool
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.RetouchUi
import com.frameflow.studio.feature.editor.navigation.EditorRoute
import com.frameflow.studio.feature.editor.navigation.EditorStartTool
import com.frameflow.studio.feature.editor.text
import com.frameflow.studio.feature.editor.work.EditorWork
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith

/** The photo editor's Retouch tool, in the editor's view model. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class RetouchViewModelTest : EditorTestRig() {
    private val picture = MediaAsset(
        id = "a1",
        uri = "content://media/external/images/media/1",
        kind = MediaKind.IMAGE,
        displayName = "Portrait.jpg",
        width = 3000,
        height = 4000,
    )
    private val oneFace = listOf(testFace())
    private val twoFaces = listOf(testFace(centerX = 0.3f, size = 0.25f), testFace(centerX = 0.7f, size = 0.2f))

    private fun photoProject(edit: PhotoEdit = PhotoEdit()): ProjectDocument =
        document(ProjectType.PHOTO).copy(assets = listOf(picture), photo = edit)

    private fun saved(): PhotoEdit = repository.activeSession("p1")!!.document.value.photo

    private val resources get() = ApplicationProvider.getApplicationContext<Context>().resources

    @Test
    fun openingRetouchFindsFaces() = runTest {
        repository.put(photoProject())
        val viewModel = viewModel()

        viewModel.openTool(EditorTool.RETOUCH)

        assertEquals(listOf("faces:a1"), faces.requests)
        val found = PhotoRetouch(oneFace, smooth = 0.5f, even = 0.3f, eyes = 0.3f, teeth = 0f)
        assertEquals(found, saved().retouch, "the faces, at the starting strengths")
        val state = viewModel.uiState.value
        assertNull(state.work)
        assertEquals(EditorTool.RETOUCH, state.tool, "the panel opens on the faces found")
        assertEquals(RetouchUi(found), state.retouch)
        assertEquals(found, state.photoEditor!!.spec!!.retouch, "the canvas draws it")
        assertTrue(state.canUndo, "finding is one step")

        viewModel.openTool(null)
        viewModel.openTool(EditorTool.RETOUCH)
        assertEquals(listOf("faces:a1"), faces.requests, "opened again, the retouch is there to change")
        assertEquals(EditorTool.RETOUCH, viewModel.uiState.value.tool)
    }

    @Test
    fun aDownloadShowsItsPercent() = runTest {
        repository.put(photoProject())
        val gate = CompletableDeferred<Unit>()
        faces.gate = gate
        faces.gateProgress = AiProgress.Downloading(0.4f)
        val viewModel = viewModel()

        viewModel.openTool(EditorTool.RETOUCH)

        assertEquals(EditorWork.FindingFaces(0.4f, downloading = true), viewModel.uiState.value.work)
        assertNull(viewModel.uiState.value.tool, "the panel waits for the faces")
        gate.complete(Unit)
        assertNull(viewModel.uiState.value.work)
        assertEquals(EditorTool.RETOUCH, viewModel.uiState.value.tool)
        assertEquals("Downloading the face model… 40%", resources.getString(R.string.editor_downloading_face_model, 40))
        assertEquals("Finding faces… 40%", resources.getString(R.string.editor_finding_faces, 40))
    }

    @Test
    fun noFaceSaysSoAndChangesNothing() = runTest {
        repository.put(photoProject())
        faces.facesResult = FacesResult.NoFace
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.openTool(EditorTool.RETOUCH)
            assertEquals(EditorEffect.ShowMessage(EditorMessage.NoFace), awaitItem())
        }
        assertNull(saved().retouch)
        assertNull(viewModel.uiState.value.tool, "nothing to change, so no panel")
        assertNull(viewModel.uiState.value.retouch)
        assertFalse(viewModel.uiState.value.canUndo)
        assertEquals("No face found", EditorMessage.NoFace.text(resources))
    }

    @Test
    fun aFailureSaysWhyAndChangesNothing() = runTest {
        repository.put(photoProject())
        faces.facesResult = FacesResult.Failed(AiFailure.ENGINE_UNAVAILABLE)
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.openTool(EditorTool.RETOUCH)
            assertEquals(EditorEffect.ShowMessage(EditorMessage.AiFailed(AiFailure.ENGINE_UNAVAILABLE)), awaitItem())
        }
        assertNull(saved().retouch)
        assertNull(viewModel.uiState.value.tool)
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun aCancelledFindChangesNothing() = runTest {
        repository.put(photoProject())
        faces.gate = CompletableDeferred()
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.RETOUCH)
        assertIs<EditorWork.FindingFaces>(viewModel.uiState.value.work)

        viewModel.cancelWork()

        assertNull(viewModel.uiState.value.work)
        assertNull(saved().retouch)
        assertNull(viewModel.uiState.value.tool)
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun findAgainKeepsTheStrengths() = runTest {
        val tuned = PhotoRetouch(oneFace, smooth = 0.8f, even = 0.1f, eyes = 0.6f, teeth = 0.4f)
        repository.put(photoProject(PhotoEdit(retouch = tuned)))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.RETOUCH)
        assertTrue(faces.requests.isEmpty(), "a retouch is there already")
        faces.facesResult = FacesResult.Found(twoFaces)

        viewModel.findFaces()

        assertEquals(listOf("faces:a1"), faces.requests)
        assertEquals(tuned.copy(faces = twoFaces), saved().retouch, "new faces; the strengths stay")
        assertEquals(EditorTool.RETOUCH, viewModel.uiState.value.tool)
        viewModel.undo()
        assertEquals(tuned, saved().retouch, "one step")
    }

    @Test
    fun aFindAgainThatFindsNoFaceKeepsTheRetouch() = runTest {
        val tuned = PhotoRetouch(oneFace, smooth = 0.8f)
        repository.put(photoProject(PhotoEdit(retouch = tuned)))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.RETOUCH)
        faces.facesResult = FacesResult.NoFace

        viewModel.effects.test {
            viewModel.findFaces()
            assertEquals(EditorEffect.ShowMessage(EditorMessage.NoFace), awaitItem())
        }

        assertEquals(tuned, saved().retouch)
        assertEquals(EditorTool.RETOUCH, viewModel.uiState.value.tool, "the panel stays on what was there")
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun slidersDraftThenCommitOnce() = runTest {
        val start = PhotoRetouch(oneFace)
        repository.put(photoProject(PhotoEdit(retouch = start)))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.RETOUCH)

        viewModel.previewRetouch(smooth = 0.7f, even = 0.3f, eyes = 0.3f, teeth = 0f)
        viewModel.previewRetouch(smooth = 0.9f, even = 0.3f, eyes = 0.3f, teeth = 0f)

        assertEquals(start.copy(smooth = 0.9f), viewModel.uiState.value.photoEditor!!.spec!!.retouch, "the canvas shows the draft")
        assertEquals(start, saved().retouch, "a draft is not saved")
        assertEquals(RetouchUi(start), viewModel.uiState.value.retouch)
        assertFalse(viewModel.uiState.value.canUndo)

        viewModel.commitRetouch(smooth = 0.9f, even = 0.3f, eyes = 0.3f, teeth = 0f)
        viewModel.commitRetouch(smooth = 0.9f, even = 0.3f, eyes = 0.3f, teeth = 0.25f)

        assertEquals(start.copy(smooth = 0.9f, teeth = 0.25f), saved().retouch)
        viewModel.undo()
        assertEquals(start.copy(smooth = 0.9f), saved().retouch)
        viewModel.undo()
        assertEquals(start, saved().retouch, "one step per release")
        assertFalse(viewModel.uiState.value.canUndo)
        assertEquals(start, viewModel.uiState.value.photoEditor!!.spec!!.retouch, "the draft went with the commit")

        viewModel.previewRetouch(smooth = 2f, even = -1f, eyes = Float.NaN, teeth = 0f)
        assertEquals(start, viewModel.uiState.value.photoEditor!!.spec!!.retouch, "a value that is not a number is not tried")
        viewModel.commitRetouch(smooth = 2f, even = -1f, eyes = 0.3f, teeth = 0f)
        assertEquals(start.copy(smooth = 1f, even = 0f), saved().retouch, "kept within 0..1")
    }

    @Test
    fun removeRetouchIsUndoable() = runTest {
        val start = PhotoRetouch(twoFaces, smooth = 0.6f)
        repository.put(photoProject(PhotoEdit(retouch = start)))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.RETOUCH)

        viewModel.removeRetouch()

        assertNull(saved().retouch)
        assertNull(viewModel.uiState.value.retouch)
        assertNull(viewModel.uiState.value.tool, "nothing left for the panel")
        assertNull(viewModel.uiState.value.photoEditor!!.spec!!.retouch)
        viewModel.undo()
        assertEquals(start, saved().retouch)
    }

    @Test
    fun theRetouchStartToolFindsFaces() = runTest {
        repository.put(photoProject())
        val viewModel = viewModel(EditorRoute("p1", startTool = EditorStartTool.RETOUCH))

        assertEquals(listOf("faces:a1"), faces.requests)
        assertEquals(EditorTool.RETOUCH, viewModel.uiState.value.tool)
        assertEquals(PhotoRetouch(oneFace), saved().retouch)
    }
}
