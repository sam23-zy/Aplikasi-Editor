package com.frameflow.studio.feature.editor

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.frameflow.studio.core.ai.cloud.CloudJobKind
import com.frameflow.studio.core.ai.cloud.CloudJobState
import com.frameflow.studio.core.ai.cloud.CloudOutcome
import com.frameflow.studio.core.ai.cloud.CloudOutput
import com.frameflow.studio.core.ai.cloud.photo.BrushPoint
import com.frameflow.studio.core.ai.cloud.photo.BrushStroke
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.CropRect
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.PhotoEdit
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ai.AiProviderId.STABILITY
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.KeyState
import com.frameflow.studio.core.model.basePhoto
import com.frameflow.studio.core.testing.PhotoCall
import com.frameflow.studio.core.testing.TestPng
import com.frameflow.studio.feature.editor.navigation.EditorRoute
import com.frameflow.studio.feature.editor.navigation.EditorStartTool
import com.frameflow.studio.feature.editor.work.EditorWork
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith

/** The photo editor's Erase tool: brushed on the whole upright photo, erased by Stability AI, swapped in as one step. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class EditorEraseTest : EditorTestRig() {
    private val original = MediaAsset(
        id = "a1",
        uri = ORIGINAL_URI,
        kind = MediaKind.IMAGE,
        displayName = "Beach.jpg",
        mimeType = "image/jpeg",
        width = 400,
        height = 300,
    )

    private fun photoProject(asset: MediaAsset = original, edit: PhotoEdit = PhotoEdit()): ProjectDocument =
        document(ProjectType.PHOTO).copy(assets = listOf(asset), photo = edit)

    private fun document(): ProjectDocument = repository.activeSession("p1")!!.document.value

    private suspend fun TestScope.connectStability() = cloud().connect(STABILITY)

    private fun dot(x: Float, y: Float) = listOf(BrushPoint(x, y))

    @Test
    fun removeSwapsInTheErasedPhotoAsOneStep() = runTest {
        repository.put(photoProject())
        connectStability()
        val vm = viewModel()
        vm.openTool(EditorTool.ERASE)
        vm.addBrushStroke(dot(0.5f, 0.5f))
        assertTrue(vm.uiState.value.erase!!.canRemove)

        vm.effects.test {
            vm.removeBrushed()
            advanceUntilIdle()
            assertEquals(EditorEffect.ShowMessage(EditorMessage.PhotoErased), awaitItem())
        }

        val stroke = BrushStroke(dot(0.5f, 0.5f), radius = 0.04f, erase = false)
        assertEquals(listOf(PhotoCall(CloudJobKind.ERASE, "p1", original, strokes = listOf(stroke))), photoCloud.calls)
        val base = document().basePhoto!!
        assertTrue(base.uri.startsWith("ff-project:erase-"), base.uri)
        assertEquals(400 to 300, base.width to base.height)
        assertTrue(File(File(File(directories.projects, "p1"), "media"), base.displayName).isFile, "kept in the project's folder")
        assertEquals(listOf(base.id), document().assets.map { it.id }, "the original leaves the project, unused")
        assertNull(vm.uiState.value.tool, "the tool closes")
        assertNull(vm.uiState.value.erase)
        assertNull(vm.uiState.value.work)
        assertTrue(cloudJobs().jobs.value.isEmpty(), "the result is used once, then let go")

        vm.undo()
        assertEquals(ORIGINAL_URI, document().basePhoto!!.uri, "one undo brings the photo back")
        assertEquals(listOf("a1"), document().assets.map { it.id })
    }

    @Test
    fun theEditorWaitsWhileStabilityErases() = runTest {
        repository.put(photoProject())
        connectStability()
        photoCloud.gate = CompletableDeferred()
        val vm = viewModel()
        vm.openTool(EditorTool.ERASE)
        vm.addBrushStroke(dot(0.5f, 0.5f))

        vm.removeBrushed()
        runCurrent()

        val work = assertIs<EditorWork.Cloud>(vm.uiState.value.work)
        assertEquals(CloudJobKind.ERASE to STABILITY, work.kind to work.provider)
        vm.addBrushStroke(dot(0.1f, 0.1f))
        assertEquals(1, vm.uiState.value.erase!!.strokes.size, "nothing is brushed while it waits")
        photoCloud.gate!!.complete(Unit)
        advanceUntilIdle()
        assertNull(vm.uiState.value.work)
        assertTrue(document().basePhoto!!.uri.startsWith("ff-project:erase-"))
    }

    @Test
    fun theBrushIsMeasuredOnTheWholeUprightPhoto() = runTest {
        val turned = original.copy(width = 4000, height = 3000, rotationDegrees = 90)
        repository.put(photoProject(turned, PhotoEdit(transform = ClipTransform(rotationDegrees = 90, crop = CropRect(0.1f, 0.2f, 0.6f, 0.9f)))))
        val stage = Bitmap.createBitmap(3, 4, Bitmap.Config.ARGB_8888)
        uprightPicture = stage
        val vm = viewModel()

        vm.openTool(EditorTool.ERASE)

        val erase = vm.uiState.value.erase!!
        assertEquals(3000 to 4000, erase.photoWidth to erase.photoHeight, "the stored photo turned upright; the crop is not shown")
        assertEquals(listOf("p1/a1/2048"), uprightRequests, "the stage reads the whole upright photo")
        assertSame(stage, vm.erasePicture.value)

        vm.openTool(null)
        assertNull(vm.erasePicture.value, "let go as the tool closes")
        assertNull(vm.uiState.value.erase)
    }

    @Test
    fun aResultForAnEarlierPhotoIsNotApplied() = runTest {
        repository.put(photoProject())
        connectStability()
        val jobs = cloudJobs()
        jobs.start("photo:p1", CloudJobKind.ERASE, STABILITY, projectId = "p1", baseAssetId = "an-earlier-photo") {
            val file = newFile("png")
            TestPng.write(file, 400, 300)
            CloudOutcome.Ok(CloudOutput.FileResult(file, "image/png"))
        }
        runCurrent()
        val made = assertIs<CloudOutput.FileResult>(assertIs<CloudJobState.Done>(jobs.jobs.value.single().state).output).file
        val vm = viewModel()

        vm.effects.test {
            advanceUntilIdle()
            assertEquals(EditorEffect.ShowMessage(EditorMessage.PhotoChangedMeanwhile), awaitItem())
        }

        assertEquals(listOf("a1"), document().assets.map { it.id }, "the photo stays as it is")
        assertFalse(vm.uiState.value.canUndo)
        assertTrue(jobs.jobs.value.isEmpty())
        assertFalse(made.exists(), "the result goes with its job")
    }

    @Test
    fun anErasedPhotoArrivesAfterTheEditorIsOpenedAgain() = runTest {
        repository.put(photoProject())
        connectStability()
        val jobs = cloudJobs()
        jobs.start("photo:p1", CloudJobKind.ERASE, STABILITY, projectId = "p1", baseAssetId = "a1") {
            val file = newFile("png")
            TestPng.write(file, 400, 300)
            CloudOutcome.Ok(CloudOutput.FileResult(file, "image/png"))
        }
        runCurrent()
        val vm = viewModel()

        vm.effects.test {
            advanceUntilIdle()
            assertEquals(EditorEffect.ShowMessage(EditorMessage.PhotoErased), awaitItem())
        }

        assertTrue(document().basePhoto!!.uri.startsWith("ff-project:erase-"))
        assertTrue(jobs.jobs.value.isEmpty())
        assertTrue(vm.uiState.value.canUndo, "one step to undo")
    }

    @Test
    fun aBrushTooWideIsRefusedBeforeSending() = runTest {
        repository.put(photoProject(original.copy(width = 10_000, height = 1_000)))
        connectStability()
        val vm = viewModel()
        vm.openTool(EditorTool.ERASE)
        vm.addBrushStroke(listOf(BrushPoint(0f, 0.5f), BrushPoint(1f, 0.5f)))

        vm.effects.test {
            vm.removeBrushed()
            advanceUntilIdle()
            assertEquals(EditorEffect.ShowMessage(EditorMessage.EraseAreaTooWide), awaitItem())
        }

        assertTrue(photoCloud.calls.isEmpty())
        assertTrue(cloudJobs().jobs.value.isEmpty(), "nothing started, nothing counted")
        assertEquals(EditorTool.ERASE, vm.uiState.value.tool, "the brush stays, to be made smaller")
        assertEquals(1, vm.uiState.value.erase!!.strokes.size)
    }

    @Test
    fun withoutAKeyNothingIsSent() = runTest {
        repository.put(photoProject())
        val vm = viewModel()
        vm.openTool(EditorTool.ERASE)
        vm.addBrushStroke(dot(0.5f, 0.5f))
        assertEquals(KeyState.NOT_SET, vm.uiState.value.erase!!.key)
        assertFalse(vm.uiState.value.erase!!.canRemove)

        vm.effects.test {
            vm.removeBrushed()
            advanceUntilIdle()
            assertEquals(EditorEffect.ShowMessage(EditorMessage.CloudFailed(CloudError.NoKey, STABILITY)), awaitItem())
        }
        assertTrue(photoCloud.calls.isEmpty())

        connectStability()
        advanceUntilIdle()
        assertEquals(KeyState.SAVED, vm.uiState.value.erase!!.key, "a key saved in Settings lets it start")
        assertTrue(vm.uiState.value.erase!!.canRemove)
    }

    @Test
    fun theEraserAndClearChangeTheStrokes() = runTest {
        repository.put(photoProject())
        val vm = viewModel()
        vm.openTool(EditorTool.ERASE)
        assertEquals(EraseUi(400, 300, key = KeyState.NOT_SET), vm.uiState.value.erase)

        vm.addBrushStroke(dot(0.2f, 0.2f))
        assertTrue(vm.uiState.value.erase!!.brushed)
        vm.setBrushSize(0.08f)
        vm.setEraser(true)
        vm.addBrushStroke(dot(0.2f, 0.2f))

        val erase = vm.uiState.value.erase!!
        assertEquals(listOf(false to 0.04f, true to 0.08f), erase.strokes.map { it.erase to it.radius })
        assertTrue(erase.eraser)
        assertFalse(erase.brushed, "the eraser took all of it off")
        assertFalse(vm.uiState.value.canUndo, "brushing is not an edit of the project")

        vm.setBrushSize(0.5f)
        assertEquals(0.10f, vm.uiState.value.erase!!.radius, "at most a tenth of the long side")
        vm.setBrushSize(0f)
        assertEquals(0.01f, vm.uiState.value.erase!!.radius)
        vm.clearBrush()
        assertTrue(vm.uiState.value.erase!!.strokes.isEmpty())
        assertFalse(vm.uiState.value.erase!!.brushed)

        vm.addBrushStroke(emptyList())
        assertTrue(vm.uiState.value.erase!!.strokes.isEmpty(), "a stroke with no points paints nothing")
        vm.setEraser(false)
        vm.addBrushStroke(dot(0.5f, 0.5f))
        vm.openTool(null)
        vm.addBrushStroke(dot(0.5f, 0.5f))
        vm.openTool(EditorTool.ERASE)
        assertEquals(EraseUi(400, 300, radius = 0.01f, key = KeyState.NOT_SET), vm.uiState.value.erase, "opened again: a clean brush of the same size")
    }

    @Test
    fun theQuickToolOpensErase() = runTest {
        repository.put(photoProject())

        val vm = viewModel(EditorRoute("p1", startTool = EditorStartTool.ERASE))

        assertEquals(EditorTool.ERASE, vm.uiState.value.tool)
        assertNotNull(vm.uiState.value.erase)
    }

    @Test
    fun eraseIsForPhotoProjects() = runTest {
        repository.put(threeClips())
        val vm = viewModel()
        vm.selectClip("c1")

        vm.openTool(EditorTool.ERASE)

        assertNull(vm.uiState.value.tool)
        assertNull(vm.uiState.value.erase)
    }

    private companion object {
        const val ORIGINAL_URI = "content://media/external/images/media/7"
    }

    @Test
    fun theErasedPhotoCanBeReportedFromTheTool() = runTest {
        repository.put(photoProject())
        connectStability()
        val vm = viewModel()
        vm.openTool(EditorTool.ERASE)
        assertFalse(vm.uiState.value.erase!!.isResult, "the photo as imported is no AI result")
        vm.addBrushStroke(dot(0.5f, 0.5f))
        vm.effects.test {
            vm.removeBrushed()
            advanceUntilIdle()
            awaitItem()
        }

        vm.openTool(EditorTool.ERASE)
        assertTrue(vm.uiState.value.erase!!.isResult)
        vm.openTool(EditorTool.UPSCALE)
        assertFalse(vm.uiState.value.upscale!!.isResult, "Erase made it, not Upscale")

        vm.openTool(null)
        vm.undo()
        vm.openTool(EditorTool.ERASE)
        assertFalse(vm.uiState.value.erase!!.isResult, "undone, the photo is the original again")
    }
}
