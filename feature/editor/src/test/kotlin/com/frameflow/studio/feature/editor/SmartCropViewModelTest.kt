package com.frameflow.studio.feature.editor

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.frameflow.studio.core.ai.engine.AiFailure
import com.frameflow.studio.core.ai.engine.AiProgress
import com.frameflow.studio.core.ai.engine.FramingResult
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.ClipFraming
import com.frameflow.studio.core.model.Easing
import com.frameflow.studio.core.model.Keyframe
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.setCanvasAspect
import com.frameflow.studio.core.model.setClipSpeed
import com.frameflow.studio.feature.editor.navigation.EditorRoute
import com.frameflow.studio.feature.editor.navigation.EditorStartTool
import com.frameflow.studio.feature.editor.work.EditorWork
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class SmartCropViewModelTest : EditorTestRig() {
    private val wide = LayerPlacement(scale = 3.16f)

    /** Faces followed through c1, which shows 0 s to 5 s of its video. */
    private fun followed(clipId: String = "c1") = ClipFraming(
        clipId = clipId,
        placement = wide.copy(centerX = 0.8f),
        keyframes = listOf(
            Keyframe(0, wide.copy(centerX = 0.8f), Easing.LINEAR),
            Keyframe(1_500_000, wide.copy(centerX = 0.2f, centerY = 0.6f), Easing.LINEAR),
        ),
        followedFaces = true,
    )

    /** No face: the cover scale, centred, with nothing to follow. */
    private fun centred(clipId: String) = ClipFraming(clipId, wide, keyframes = emptyList(), followedFaces = false)

    private fun saved(id: String = "p1"): ProjectDocument = repository.activeSession(id)!!.document.value

    private val resources get() = ApplicationProvider.getApplicationContext<Context>().resources

    @Test
    fun smartCropIsOneUndoStep() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        val before = saved().timeline.clips
        faces.framingResult = FramingResult.Framed(listOf(followed("c1"), centred("c2"), centred("c3")))

        viewModel.effects.test {
            viewModel.smartCrop()
            assertEquals(EditorEffect.ShowMessage(EditorMessage.SmartCropDone(followed = 1, centred = 2)), awaitItem())
        }

        assertEquals(listOf("follow:p1"), faces.requests)
        val (c1, c2, c3) = saved().timeline.clips
        assertEquals(followed().placement, c1.placement)
        assertEquals(followed().keyframes, c1.keyframes, "the path follows the faces")
        assertEquals(wide, c2.placement)
        assertEquals(emptyList(), c2.keyframes)
        assertEquals(wide, c3.placement)
        assertNull(viewModel.uiState.value.work)

        viewModel.undo()

        assertEquals(before, saved().timeline.clips, "one undo puts every clip back")
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun cancelledSmartCropChangesNothing() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        val before = saved().timeline.clips
        faces.framingResult = FramingResult.Framed(listOf(followed()))
        val gate = CompletableDeferred<Unit>().also { faces.gate = it }

        viewModel.smartCrop()

        assertIs<EditorWork.SmartCropping>(viewModel.uiState.value.work)
        viewModel.cancelWork()
        gate.complete(Unit)

        assertNull(viewModel.uiState.value.work)
        assertEquals(before, saved().timeline.clips)
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun theSummarySaysHowManyWereCentred() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        faces.framingResult = FramingResult.Framed(listOf(followed("c1"), followed("c2").copy(keyframes = emptyList()), centred("c3")))

        viewModel.effects.test {
            viewModel.smartCrop()
            assertEquals(EditorEffect.ShowMessage(EditorMessage.SmartCropDone(followed = 2, centred = 1)), awaitItem())
        }

        assertEquals(
            "Smart crop followed faces in 4 clips. 1 clip had no faces, so it is centred.",
            EditorMessage.SmartCropDone(followed = 4, centred = 1).text(resources),
        )
        assertEquals(
            "Smart crop followed faces in 1 clip. 2 clips had no faces, so they are centred.",
            EditorMessage.SmartCropDone(followed = 1, centred = 2).text(resources),
        )
        assertEquals("Smart crop followed faces in 3 clips.", EditorMessage.SmartCropDone(followed = 3, centred = 0).text(resources))
        assertEquals("No faces were found, so the clip is centred.", EditorMessage.SmartCropDone(followed = 0, centred = 1).text(resources))
        assertEquals("No faces were found, so the 3 clips are centred.", EditorMessage.SmartCropDone(followed = 0, centred = 3).text(resources))
    }

    @Test
    fun progressNamesTheClip() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        faces.gate = CompletableDeferred()
        faces.gateProgress = AiProgress.Working(0.5f, part = 2, of = 4)

        viewModel.smartCrop()

        // Clip 2 of 4, half done: 37.5% of the whole, shown in whole percent.
        assertEquals(EditorWork.SmartCropping(0.37f, part = 2, of = 4), viewModel.uiState.value.work)
        assertEquals("Following faces… clip 2 of 4", resources.getString(R.string.editor_following_faces, 2, 4))
    }

    @Test
    fun aDownloadShowsItsPercent() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        faces.gate = CompletableDeferred()
        faces.gateProgress = AiProgress.Downloading(0.4f)

        viewModel.smartCrop()

        // While it downloads, the dialog shows the download's percent, not which clip it is on.
        val work = assertIs<EditorWork.SmartCropping>(viewModel.uiState.value.work)
        assertEquals(0.4f, work.progress)
        assertTrue(work.downloading)
    }

    @Test
    fun aFailureChangesNothing() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        val before = saved().timeline.clips
        faces.framingResult = FramingResult.Failed(AiFailure.ENGINE_UNAVAILABLE)

        viewModel.effects.test {
            viewModel.smartCrop()
            assertEquals(EditorEffect.ShowMessage(EditorMessage.AiFailed(AiFailure.ENGINE_UNAVAILABLE)), awaitItem())
        }

        assertEquals(before, saved().timeline.clips)
        assertFalse(viewModel.uiState.value.canUndo)
        assertNull(viewModel.uiState.value.work)
    }

    @Test
    fun clipsThatCouldNotBeReadSaySo() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        faces.framingResult = FramingResult.Framed(emptyList())

        viewModel.effects.test {
            viewModel.smartCrop()
            assertEquals(EditorEffect.ShowMessage(EditorMessage.AiFailed(AiFailure.UNREADABLE)), awaitItem())
        }

        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun nothingToFrameSaysSoWithoutStarting() = runTest {
        // 1 s of video at 4x: a quarter of a second on the timeline, too short to follow.
        repository.put(project(video(1, seconds = 1)).setClipSpeed("c1", 4f, 1))
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.smartCrop()
            assertEquals(EditorEffect.ShowMessage(EditorMessage.NothingToFrame), awaitItem())
        }

        assertEquals(emptyList(), faces.requests)
        assertNull(viewModel.uiState.value.work)
        assertEquals("No video or photo to frame", EditorMessage.NothingToFrame.text(resources))
    }

    @Test
    fun quickReframeTurnsTheRatioThenFollows() = runTest {
        // A 1920×1080 clip in a 16:9 project turns to 9:16.
        repository.put(project(video(1, seconds = 5)).setCanvasAspect(AspectRatio.Landscape16x9, 1))
        faces.framingResult = FramingResult.Framed(listOf(followed()))

        val viewModel = viewModel(route = EditorRoute("p1", startTool = EditorStartTool.SMART_CROP))

        assertEquals(AspectRatio.Portrait9x16, saved().canvas.aspectRatio)
        assertEquals(listOf("follow:p1"), faces.requests)
        assertEquals(AspectRatio.Portrait9x16, faces.followed.single().canvas.aspectRatio, "faces are followed in the new frame")
        assertEquals(followed().keyframes, saved().timeline.clips.single().keyframes)
        assertEquals(EditorTool.RATIO, viewModel.uiState.value.tool, "the ratio and Smart crop stay at hand")

        // A 1080×1920 clip in a 9:16 project turns to 16:9.
        repository.put(project(video(2, seconds = 5).copy(width = 1080, height = 1920)).copy(id = "p2"))
        faces.framingResult = FramingResult.Framed(listOf(followed()))

        viewModel(route = EditorRoute("p2", startTool = EditorStartTool.SMART_CROP))

        assertEquals(AspectRatio.Landscape16x9, saved("p2").canvas.aspectRatio)
        assertEquals(listOf("follow:p1", "follow:p2"), faces.requests)
    }

    @Test
    fun quickReframeTurnsASquareVideoUpright() = runTest {
        repository.put(project(video(1, seconds = 5).copy(width = 1080, height = 1080)).setCanvasAspect(AspectRatio.Square, 1))

        viewModel(route = EditorRoute("p1", startTool = EditorStartTool.SMART_CROP))

        assertEquals(AspectRatio.Portrait9x16, saved().canvas.aspectRatio)
        assertEquals(listOf("follow:p1"), faces.requests)
    }

    @Test
    fun quickReframeRunsOnceAfterTheScreenComesBack() = runTest {
        repository.put(project(video(1, seconds = 5)).setCanvasAspect(AspectRatio.Landscape16x9, 1))
        val savedState = androidx.lifecycle.SavedStateHandle()
        viewModel(route = EditorRoute("p1", startTool = EditorStartTool.SMART_CROP), savedState = savedState)

        viewModel(route = EditorRoute("p1", startTool = EditorStartTool.SMART_CROP), savedState = savedState)

        assertEquals(listOf("follow:p1"), faces.requests, "a start tool runs once")
    }
}
