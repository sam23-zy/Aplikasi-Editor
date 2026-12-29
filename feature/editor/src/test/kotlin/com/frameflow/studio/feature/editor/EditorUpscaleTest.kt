package com.frameflow.studio.feature.editor

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.frameflow.studio.core.ai.cloud.CloudJobKind
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ai.AiProviderId.STABILITY
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.KeyState
import com.frameflow.studio.core.model.basePhoto
import com.frameflow.studio.core.testing.PhotoCall
import com.frameflow.studio.feature.editor.navigation.EditorRoute
import com.frameflow.studio.feature.editor.navigation.EditorStartTool
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith

/** The photo editor's Upscale and Enhance tools: Stability AI's upscalers, the result swapped in as one step. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class EditorUpscaleTest : EditorTestRig() {
    private val original = MediaAsset(
        id = "a1",
        uri = ORIGINAL_URI,
        kind = MediaKind.IMAGE,
        displayName = "Room.jpg",
        mimeType = "image/jpeg",
        width = 800,
        height = 600,
    )

    private fun photoProject(asset: MediaAsset = original): ProjectDocument = document(ProjectType.PHOTO).copy(assets = listOf(asset))

    private fun document(): ProjectDocument = repository.activeSession("p1")!!.document.value

    private suspend fun TestScope.connectStability() = cloud().connect(STABILITY)

    @Test
    fun upscaleSwapsInTheBiggerPhoto() = runTest {
        repository.put(photoProject())
        connectStability()
        photoCloud.resultWidth = 1600
        photoCloud.resultHeight = 1200
        val vm = viewModel()
        vm.openTool(EditorTool.UPSCALE)
        assertEquals(UpscaleUi(800, 600, factor = 2, allowed = true, key = KeyState.SAVED), vm.uiState.value.upscale)

        vm.effects.test {
            vm.upscalePhoto()
            advanceUntilIdle()
            assertEquals(EditorEffect.ShowMessage(EditorMessage.PhotoUpscaled(1600, 1200)), awaitItem())
        }

        assertEquals(listOf(PhotoCall(CloudJobKind.UPSCALE, "p1", original, factor = 2)), photoCloud.calls)
        val base = document().basePhoto!!
        assertTrue(base.uri.startsWith("ff-project:upscale-"), base.uri)
        assertEquals(1600 to 1200, base.width to base.height)
        assertNull(vm.uiState.value.tool, "the tool closes")
        assertNull(vm.uiState.value.upscale)
        assertTrue(cloudJobs().jobs.value.isEmpty())

        vm.undo()
        assertEquals(ORIGINAL_URI, document().basePhoto!!.uri)
    }

    @Test
    fun fourTimesCanBeAsked() = runTest {
        repository.put(photoProject())
        connectStability()
        val vm = viewModel()
        vm.openTool(EditorTool.UPSCALE)

        vm.setUpscaleFactor(4)
        assertEquals(4, vm.uiState.value.upscale!!.factor)
        vm.setUpscaleFactor(3)
        assertEquals(4, vm.uiState.value.upscale!!.factor, "only 2× and 4× are offered")
        vm.upscalePhoto()
        advanceUntilIdle()

        assertEquals(4, photoCloud.calls.single().factor)
    }

    @Test
    fun aLargePhotoIsNotOfferedUpscale() = runTest {
        repository.put(photoProject(original.copy(width = 4000, height = 3000)))
        connectStability()
        val vm = viewModel()
        vm.openTool(EditorTool.UPSCALE)

        assertFalse(vm.uiState.value.upscale!!.allowed)
        vm.upscalePhoto()
        advanceUntilIdle()

        assertTrue(photoCloud.calls.isEmpty(), "nothing is sent")
        assertTrue(cloudJobs().jobs.value.isEmpty())
        assertEquals(EditorTool.UPSCALE, vm.uiState.value.tool)
    }

    @Test
    fun theUprightSizeIsWhatIsJudged() = runTest {
        // 1600 × 500 stored turned: upright it is 500 × 1600, a side too long all the same.
        repository.put(photoProject(original.copy(width = 1600, height = 500, rotationDegrees = 90)))
        connectStability()
        val vm = viewModel()
        vm.openTool(EditorTool.UPSCALE)

        val upscale = vm.uiState.value.upscale!!
        assertEquals(500 to 1600, upscale.width to upscale.height)
        assertFalse(upscale.allowed)
    }

    @Test
    fun withoutAKeyNothingIsSent() = runTest {
        repository.put(photoProject())
        val vm = viewModel()
        vm.openTool(EditorTool.UPSCALE)
        assertEquals(KeyState.NOT_SET, vm.uiState.value.upscale!!.key)

        vm.effects.test {
            vm.upscalePhoto()
            advanceUntilIdle()
            assertEquals(EditorEffect.ShowMessage(EditorMessage.CloudFailed(CloudError.NoKey, STABILITY)), awaitItem())
        }
        assertTrue(photoCloud.calls.isEmpty())
    }

    @Test
    fun enhanceSendsTheDescription() = runTest {
        repository.put(photoProject())
        connectStability()
        val vm = viewModel()
        vm.openTool(EditorTool.ENHANCE)
        assertEquals(EnhanceUi(800, 600, allowed = true, key = KeyState.SAVED), vm.uiState.value.enhance)

        vm.setEnhanceDescription("a cat")
        vm.effects.test {
            vm.enhancePhoto()
            advanceUntilIdle()
            assertEquals(EditorEffect.ShowMessage(EditorMessage.PhotoEnhanced), awaitItem())
        }

        assertEquals("a cat", photoCloud.calls.single().description)
        assertEquals(CloudJobKind.ENHANCE, photoCloud.calls.single().kind)
        assertTrue(document().basePhoto!!.uri.startsWith("ff-project:enhance-"))
        assertNull(vm.uiState.value.tool)
    }

    @Test
    fun aBlankDescriptionIsLeftToTheService() = runTest {
        repository.put(photoProject())
        connectStability()
        val vm = viewModel()
        vm.openTool(EditorTool.ENHANCE)

        vm.setEnhanceDescription("   ")
        vm.enhancePhoto()
        advanceUntilIdle()

        assertNull(photoCloud.calls.single().description)
    }

    @Test
    fun theDescriptionIsCutAt1000() = runTest {
        repository.put(photoProject())
        val vm = viewModel()
        vm.openTool(EditorTool.ENHANCE)

        vm.setEnhanceDescription("a".repeat(1200))

        assertEquals(1000, vm.uiState.value.enhance!!.description.length)
    }

    @Test
    fun aPhotoTooLongOrLargeIsNotOfferedEnhance() = runTest {
        repository.put(photoProject(original.copy(width = 1100, height = 1000)))
        connectStability()
        val vm = viewModel()
        vm.openTool(EditorTool.ENHANCE)

        assertFalse(vm.uiState.value.enhance!!.allowed)
        vm.enhancePhoto()
        advanceUntilIdle()
        assertTrue(photoCloud.calls.isEmpty())
    }

    @Test
    fun theQuickToolsOpenUpscaleAndEnhance() = runTest {
        repository.put(photoProject())
        val upscaling = viewModel(EditorRoute("p1", startTool = EditorStartTool.UPSCALE))
        advanceUntilIdle()
        assertEquals(EditorTool.UPSCALE, upscaling.uiState.value.tool)
        assertNotNull(upscaling.uiState.value.upscale)
        upscaling.close()
        advanceUntilIdle()

        val enhancing = viewModel(EditorRoute("p1", startTool = EditorStartTool.ENHANCE))
        advanceUntilIdle()
        assertEquals(EditorTool.ENHANCE, enhancing.uiState.value.tool)
        assertNotNull(enhancing.uiState.value.enhance)
    }

    @Test
    fun upscaleAndEnhanceAreForPhotoProjects() = runTest {
        repository.put(threeClips())
        val vm = viewModel()

        vm.openTool(EditorTool.UPSCALE)
        assertNull(vm.uiState.value.tool)
        vm.openTool(EditorTool.ENHANCE)
        assertNull(vm.uiState.value.tool)
        assertNull(vm.uiState.value.upscale)
        assertNull(vm.uiState.value.enhance)
    }

    private companion object {
        const val ORIGINAL_URI = "content://media/external/images/media/8"
    }

    @Test
    fun theUpscaledPhotoCanBeReportedFromTheTool() = runTest {
        repository.put(photoProject())
        connectStability()
        photoCloud.resultWidth = 1600
        photoCloud.resultHeight = 1200
        val vm = viewModel()
        vm.openTool(EditorTool.UPSCALE)
        assertFalse(vm.uiState.value.upscale!!.isResult, "the photo as imported is no AI result")
        vm.effects.test {
            vm.upscalePhoto()
            advanceUntilIdle()
            awaitItem()
        }

        vm.openTool(EditorTool.UPSCALE)
        assertTrue(vm.uiState.value.upscale!!.isResult)
        vm.openTool(EditorTool.ENHANCE)
        assertFalse(vm.uiState.value.enhance!!.isResult, "Upscale made it, not Enhance")
    }

    @Test
    fun theEnhancedPhotoCanBeReportedFromTheTool() = runTest {
        repository.put(photoProject())
        connectStability()
        val vm = viewModel()
        vm.openTool(EditorTool.ENHANCE)
        assertFalse(vm.uiState.value.enhance!!.isResult)
        vm.effects.test {
            vm.enhancePhoto()
            advanceUntilIdle()
            awaitItem()
        }

        vm.openTool(EditorTool.ENHANCE)
        assertTrue(vm.uiState.value.enhance!!.isResult)
        vm.openTool(EditorTool.UPSCALE)
        assertFalse(vm.uiState.value.upscale!!.isResult, "Enhance made it, not Upscale")
    }
}
