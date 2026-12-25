package com.frameflow.studio.feature.editor.photo

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.frameflow.studio.core.ai.engine.AiFailure
import com.frameflow.studio.core.ai.engine.AiProgress
import com.frameflow.studio.core.ai.engine.CutoutResult
import com.frameflow.studio.core.model.CutoutBackground
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.OwnedMedia
import com.frameflow.studio.core.model.PhotoCutout
import com.frameflow.studio.core.model.PhotoEdit
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.addImageLayers
import com.frameflow.studio.core.model.setCutoutBackgroundPhoto
import com.frameflow.studio.core.testing.FakeSubjectCutter
import com.frameflow.studio.feature.editor.CutoutUi
import com.frameflow.studio.feature.editor.EditorEffect
import com.frameflow.studio.feature.editor.EditorMessage
import com.frameflow.studio.feature.editor.EditorTestRig
import com.frameflow.studio.feature.editor.EditorTool
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.navigation.EditorRoute
import com.frameflow.studio.feature.editor.navigation.EditorStartTool
import com.frameflow.studio.feature.editor.text
import com.frameflow.studio.feature.editor.work.EditorWork
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith

/** The photo editor's Cut out tool, and a layer's Cut out, in the editor's view model. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class CutoutViewModelTest : EditorTestRig() {
    private val picture = MediaAsset(
        id = "a1",
        uri = "content://media/external/images/media/1",
        kind = MediaKind.IMAGE,
        displayName = "IMG_1.jpg",
        width = 4000,
        height = 3000,
    )
    private val logo = MediaAsset(
        id = "a2",
        uri = "content://media/external/images/media/2",
        kind = MediaKind.IMAGE,
        displayName = "Logo.png",
        width = 800,
        height = 600,
    )
    private val mask1 = OwnedMedia.projectUri("cutout-mask1.png")
    private val mask2 = OwnedMedia.projectUri("cutout-mask2.png")

    private fun photoProject(edit: PhotoEdit = PhotoEdit()): ProjectDocument =
        document(ProjectType.PHOTO).copy(assets = listOf(picture), photo = edit)

    private fun current(): ProjectDocument = repository.activeSession("p1")!!.document.value

    private fun saved(): PhotoEdit = current().photo

    private val resources get() = ApplicationProvider.getApplicationContext<Context>().resources

    @Test
    fun openingCutOutFindsTheSubject() = runTest {
        repository.put(photoProject())
        val viewModel = viewModel()

        viewModel.openTool(EditorTool.CUT_OUT)

        assertEquals(listOf("find:a1"), cutter.requests)
        assertEquals(PhotoCutout(mask1, CutoutBackground.None, feather = 0.3f, edge = 0f), saved().cutout)
        val state = viewModel.uiState.value
        assertNull(state.work)
        assertEquals(EditorTool.CUT_OUT, state.tool, "the panel opens on the subject found")
        assertEquals(CutoutUi(PhotoCutout(mask1), backgroundName = null), state.cutout)
        val drawn = state.photoEditor!!.spec!!.cutout!!.maskUri
        assertTrue(drawn.endsWith("/projects/p1/media/cutout-mask1.png"), "the canvas draws the mask from the project's files: $drawn")
        assertTrue(state.canUndo, "finding is one step")

        viewModel.openTool(null)
        viewModel.openTool(EditorTool.CUT_OUT)
        assertEquals(listOf("find:a1"), cutter.requests, "opened again, the cut-out is there to change")
        assertEquals(EditorTool.CUT_OUT, viewModel.uiState.value.tool)
    }

    @Test
    fun aDownloadShowsItsPercent() = runTest {
        repository.put(photoProject())
        val gate = CompletableDeferred<Unit>()
        cutter.gate = gate
        cutter.gateProgress = AiProgress.Downloading(0.4f)
        val viewModel = viewModel()

        viewModel.openTool(EditorTool.CUT_OUT)

        assertEquals(EditorWork.FindingSubject(0.4f, downloading = true), viewModel.uiState.value.work)
        assertNull(viewModel.uiState.value.tool, "the panel waits for the subject")
        gate.complete(Unit)
        assertNull(viewModel.uiState.value.work)
        assertEquals(EditorTool.CUT_OUT, viewModel.uiState.value.tool)
        assertEquals("Downloading the cut-out model… 40%", resources.getString(R.string.editor_downloading_cutout_model, 40))
        assertEquals("Finding the subject… 40%", resources.getString(R.string.editor_finding_subject, 40))
    }

    @Test
    fun findingShowsHowFarItHasCome() = runTest {
        repository.put(photoProject())
        val gate = CompletableDeferred<Unit>()
        cutter.gate = gate
        cutter.gateProgress = AiProgress.Working(0.25f)
        val viewModel = viewModel()

        viewModel.openTool(EditorTool.CUT_OUT)

        assertEquals(EditorWork.FindingSubject(0.25f, downloading = false), viewModel.uiState.value.work)
        gate.complete(Unit)
        assertNull(viewModel.uiState.value.work)
    }

    @Test
    fun noSubjectSaysSoAndChangesNothing() = runTest {
        repository.put(photoProject())
        cutter.findResult = CutoutResult.NoSubject
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.openTool(EditorTool.CUT_OUT)
            assertEquals(EditorEffect.ShowMessage(EditorMessage.NoSubject), awaitItem())
        }
        assertNull(saved().cutout)
        assertNull(viewModel.uiState.value.tool, "nothing to change, so no panel")
        assertNull(viewModel.uiState.value.cutout)
        assertFalse(viewModel.uiState.value.canUndo)
        assertEquals("No subject found", EditorMessage.NoSubject.text(resources))
    }

    @Test
    fun aFailureSaysWhyAndChangesNothing() = runTest {
        repository.put(photoProject())
        cutter.findResult = CutoutResult.Failed(AiFailure.DOWNLOAD_FAILED)
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.openTool(EditorTool.CUT_OUT)
            assertEquals(EditorEffect.ShowMessage(EditorMessage.AiFailed(AiFailure.DOWNLOAD_FAILED)), awaitItem())
        }
        assertNull(saved().cutout)
        assertNull(viewModel.uiState.value.tool)
        assertFalse(viewModel.uiState.value.canUndo)
        val sentences = AiFailure.entries.map { EditorMessage.AiFailed(it).text(resources) }
        assertEquals(AiFailure.entries.size, sentences.toSet().size, "one sentence per failure: $sentences")
        assertTrue(sentences.all { it.isNotBlank() })
    }

    @Test
    fun aCancelledFindChangesNothing() = runTest {
        repository.put(photoProject())
        cutter.gate = CompletableDeferred()
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.CUT_OUT)
        assertIs<EditorWork.FindingSubject>(viewModel.uiState.value.work)

        viewModel.cancelWork()

        assertNull(viewModel.uiState.value.work)
        assertNull(saved().cutout)
        assertNull(viewModel.uiState.value.tool)
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun findAgainKeepsTheEarlierMask() = runTest {
        repository.put(photoProject())
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.CUT_OUT)
        viewModel.setCutoutBackground(CutoutBackground.Colour(0xFFFFFFFF))
        cutter.findResult = CutoutResult.Mask(mask2)

        viewModel.findSubject()

        assertEquals(listOf("find:a1", "find:a1"), cutter.requests)
        assertNotEquals(mask1, mask2)
        assertEquals(PhotoCutout(mask2, CutoutBackground.Colour(0xFFFFFFFF)), saved().cutout, "a new mask; the background stays")
        assertEquals(EditorTool.CUT_OUT, viewModel.uiState.value.tool)
        viewModel.undo()
        assertEquals(PhotoCutout(mask1, CutoutBackground.Colour(0xFFFFFFFF)), saved().cutout, "undo has the mask it needs")
        assertEquals(EditorTool.CUT_OUT, viewModel.uiState.value.tool)
    }

    @Test
    fun backgroundChoicesAreOneUndoStepEach() = runTest {
        repository.put(photoProject(PhotoEdit(cutout = PhotoCutout(mask1))))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.CUT_OUT)
        assertTrue(cutter.requests.isEmpty(), "a cut-out is there already")
        assertEquals(
            listOf(0xFFFFFFFF, 0xFF000000, 0xFF808080, 0xFFF3EBDD, 0xFFBFD9F2, 0xFFCDEBD9, 0xFFF2CBD0, 0xFFE3C99F),
            CUTOUT_SWATCHES,
        )

        viewModel.setCutoutBackground(CutoutBackground.Colour(CUTOUT_SWATCHES[3]))
        viewModel.setCutoutBackground(CutoutBackground.Blur(0.7f))
        viewModel.setCutoutBackground(CutoutBackground.None)

        assertEquals(CutoutBackground.None, saved().cutout!!.background)
        viewModel.undo()
        assertEquals(CutoutBackground.Blur(0.7f), saved().cutout!!.background)
        viewModel.undo()
        assertEquals(CutoutBackground.Colour(0xFFF3EBDD), saved().cutout!!.background)
        viewModel.undo()
        assertEquals(CutoutBackground.None, saved().cutout!!.background)
        assertFalse(viewModel.uiState.value.canUndo)
        assertEquals(EditorTool.CUT_OUT, viewModel.uiState.value.tool)
    }

    @Test
    fun aPhotoBehindTheSubjectComesFromTheGalleryAndUndoes() = runTest {
        repository.put(photoProject(PhotoEdit(cutout = PhotoCutout(mask1))))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.CUT_OUT)

        viewModel.effects.test {
            viewModel.pickCutoutPhoto()
            assertEquals(EditorEffect.PickCutoutPhoto("p1"), awaitItem())
        }
        // The gallery sets it through the project's session.
        repository.activeSession("p1")!!.edit { it.setCutoutBackgroundPhoto(logo, nowMillis = 2) }

        assertEquals(CutoutBackground.Photo("a2"), saved().cutout!!.background)
        assertEquals(CutoutUi(PhotoCutout(mask1, CutoutBackground.Photo("a2")), backgroundName = "Logo.png"), viewModel.uiState.value.cutout)
        viewModel.undo()
        assertEquals(CutoutBackground.None, saved().cutout!!.background)
        assertNull(current().asset("a2"), "the photo leaves with nothing using it")
    }

    @Test
    fun featherAndEdgeDraftsAreNotSaved() = runTest {
        repository.put(photoProject(PhotoEdit(cutout = PhotoCutout(mask1))))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.CUT_OUT)

        viewModel.previewCutout(feather = 0.6f, edge = -0.2f)
        viewModel.previewCutout(feather = 0.8f, edge = -0.4f)

        val shown = viewModel.uiState.value.photoEditor!!.spec!!.cutout!!
        assertEquals(0.8f, shown.feather)
        assertEquals(-0.4f, shown.edge)
        assertEquals(PhotoCutout(mask1), saved().cutout, "a draft is not saved")
        assertFalse(viewModel.uiState.value.canUndo)

        viewModel.commitCutout(feather = 0.8f, edge = -0.4f)

        assertEquals(PhotoCutout(mask1, feather = 0.8f, edge = -0.4f), saved().cutout)
        viewModel.undo()
        assertEquals(PhotoCutout(mask1), saved().cutout, "one step")
        assertEquals(0.3f, viewModel.uiState.value.photoEditor!!.spec!!.cutout!!.feather, "the draft went with the commit")
    }

    @Test
    fun removeCutoutIsUndoable() = runTest {
        repository.put(photoProject(PhotoEdit(cutout = PhotoCutout(mask1, CutoutBackground.Blur()))))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.CUT_OUT)

        viewModel.removeCutout()

        assertNull(saved().cutout)
        assertNull(viewModel.uiState.value.cutout)
        assertNull(viewModel.uiState.value.tool, "nothing left for the panel")
        assertNull(viewModel.uiState.value.photoEditor!!.spec!!.cutout)
        viewModel.undo()
        assertEquals(PhotoCutout(mask1, CutoutBackground.Blur()), saved().cutout)
    }

    @Test
    fun aLayerCutOutSwapsItsPicture() = runTest {
        repository.put(photoProject().addImageLayers(listOf(logo), newId = { "l1" }, nowMillis = 1))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.LAYERS)
        viewModel.selectLayer("l1")
        val before = saved().layers.single()

        viewModel.cutOutLayer("l1")

        assertEquals(listOf("cutOut:a2"), cutter.requests)
        val swapped = saved().layers.single()
        assertEquals(before.copy(assetId = "cut-a2"), swapped, "the layer keeps its place, width, turn and opacity")
        assertEquals(FakeSubjectCutter.cutOutOf(logo).uri, current().asset("cut-a2")!!.uri)
        assertNull(current().asset("a2"), "the old picture leaves with nothing using it")
        assertEquals("l1", viewModel.uiState.value.photoEditor!!.selectedLayerId, "still picked")
        assertEquals(EditorTool.LAYERS, viewModel.uiState.value.tool)

        viewModel.undo()
        assertEquals(before, saved().layers.single())
        assertEquals(logo, current().asset("a2"))

        cutter.cutOutResult = CutoutResult.NoSubject
        viewModel.effects.test {
            viewModel.cutOutLayer("l1")
            assertEquals(EditorEffect.ShowMessage(EditorMessage.NoSubject), awaitItem())
        }
        assertEquals(before, saved().layers.single(), "no subject, no change")
    }

    @Test
    fun aLayerAlreadyCutOutIsNotCutAgain() = runTest {
        repository.put(photoProject().addImageLayers(listOf(logo), newId = { "l1" }, nowMillis = 1))
        val viewModel = viewModel()
        viewModel.cutOutLayer("l1")
        assertEquals("cut-a2", saved().layers.single().assetId)

        viewModel.cutOutLayer("l1")

        assertEquals(listOf("cutOut:a2"), cutter.requests, "a cut-out picture has no background left to cut away")
        assertNull(viewModel.uiState.value.work)
    }

    @Test
    fun theCutOutStartToolFindsTheSubject() = runTest {
        repository.put(photoProject())
        val viewModel = viewModel(EditorRoute("p1", startTool = EditorStartTool.CUT_OUT))

        assertEquals(listOf("find:a1"), cutter.requests)
        assertEquals(EditorTool.CUT_OUT, viewModel.uiState.value.tool)
        assertEquals(PhotoCutout(mask1), saved().cutout)
    }
}
