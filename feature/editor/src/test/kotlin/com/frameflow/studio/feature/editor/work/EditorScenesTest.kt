package com.frameflow.studio.feature.editor.work

import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.frameflow.studio.core.model.EditorState
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.setClipSpeed
import com.frameflow.studio.feature.editor.EditorEffect
import com.frameflow.studio.feature.editor.EditorMessage
import com.frameflow.studio.feature.editor.EditorTestRig
import com.frameflow.studio.feature.editor.navigation.EditorRoute
import com.frameflow.studio.feature.editor.navigation.EditorStartTool
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class EditorScenesTest : EditorTestRig() {
    @Test
    fun scenesSplitTheClipAsOneUndoStep() = runTest {
        repository.put(threeClips(EditorState(selectedClipId = "c1")))
        val viewModel = viewModel()
        scenes.cuts = listOf(1_000_000, 1_200_000, 2_500_000, 4_800_000)
        val (first, second) = List(2) { "n${nextId + 1 + it}" }

        viewModel.effects.test {
            viewModel.findScenes()
            assertEquals(EditorEffect.ShowMessage(EditorMessage.ScenesSplit(3)), awaitItem())
        }

        // 1.2 s is too near the cut at 1 s, and 4.8 s too near the clip's end.
        assertEquals(listOf(Triple("a1", 0L, 5_000_000L)), scenes.requests, "the clip's trimmed source")
        assertEquals(listOf("c1", first, second, "c2", "c3"), viewModel.clipIds())
        assertEquals(listOf(0L, 1_000_000L, 2_500_000L, 5_000_000L), saved().timeline.clips.take(4).map { it.startUs })
        assertNull(viewModel.uiState.value.work)

        viewModel.undo()

        assertEquals(listOf("c1", "c2", "c3"), viewModel.clipIds(), "one undo restores the single clip")
        assertEquals(5_000_000L, saved().timeline.clips.first().durationUs)
    }

    @Test
    fun noScenesSaysSo() = runTest {
        repository.put(threeClips(EditorState(selectedClipId = "c2")))
        val viewModel = viewModel()
        // Inside the clip's source, but too near its start to make a scene.
        scenes.cuts = listOf(200_000)

        viewModel.effects.test {
            viewModel.findScenes()
            assertEquals(EditorEffect.ShowMessage(EditorMessage.NoScenes), awaitItem())
        }

        assertEquals(listOf("c1", "c2", "c3"), viewModel.clipIds())
        assertFalse(viewModel.uiState.value.canUndo)
        assertNull(viewModel.uiState.value.work)
    }

    @Test
    fun aClipThatCannotBeReadSaysSo() = runTest {
        repository.put(threeClips(EditorState(selectedClipId = "c2")))
        val viewModel = viewModel()
        scenes.failure = IOException("No frame could be read")

        viewModel.effects.test {
            viewModel.findScenes()
            assertEquals(EditorEffect.ShowMessage(EditorMessage.ScenesFailed), awaitItem())
        }

        assertEquals(listOf("c1", "c2", "c3"), viewModel.clipIds())
        assertFalse(viewModel.uiState.value.canUndo)
        assertNull(viewModel.uiState.value.work)
    }

    @Test
    fun cancellingScenesChangesNothing() = runTest {
        repository.put(threeClips(EditorState(selectedClipId = "c1")))
        val viewModel = viewModel()
        scenes.cuts = listOf(2_000_000)
        val gate = CompletableDeferred<Unit>().also { scenes.gate = it }
        viewModel.togglePlay()

        viewModel.findScenes()

        assertEquals(EditorWork.FindingScenes(0.5f), viewModel.uiState.value.work)
        assertFalse(viewModel.uiState.value.preview.isPlaying, "the preview waits")

        viewModel.cancelWork()
        gate.complete(Unit)

        assertNull(viewModel.uiState.value.work)
        assertEquals(listOf("c1", "c2", "c3"), viewModel.clipIds())
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun shortClipsAreNotLookedThrough() = runTest {
        // c2 is 1 s of video at 2x: half a second on the timeline.
        repository.put(project(video(1, seconds = 5), video(2, seconds = 1), editorState = EditorState(selectedClipId = "c2")).setClipSpeed("c2", 2f, 1))
        val viewModel = viewModel()

        viewModel.findScenes()

        assertEquals(emptyList(), scenes.requests)
        assertNull(viewModel.uiState.value.work)
    }

    @Test
    fun quickScenesStartsFindingAtOnce() = runTest {
        repository.put(project(video(1, seconds = 8)))
        scenes.gate = CompletableDeferred()
        val savedState = SavedStateHandle()

        val viewModel = viewModel(route = EditorRoute("p1", startTool = EditorStartTool.SCENES), savedState = savedState)

        assertEquals("c1", viewModel.uiState.value.selectedClipId)
        assertEquals(EditorWork.FindingScenes(0.5f), viewModel.uiState.value.work)
        assertEquals(listOf(Triple("a1", 0L, 8_000_000L)), scenes.requests)
    }

    @Test
    fun quickScenesOnAVeryShortVideoSaysThereAreNone() = runTest {
        // 1 s of video at 2x: too short to hold two scenes of half a second.
        repository.put(project(video(1, seconds = 1)).setClipSpeed("c1", 2f, 1))

        val viewModel = viewModel(route = EditorRoute("p1", startTool = EditorStartTool.SCENES))

        viewModel.effects.test {
            assertEquals(EditorEffect.ShowMessage(EditorMessage.NoScenes), awaitItem())
        }
        assertEquals(emptyList(), scenes.requests)
        assertEquals("c1", viewModel.uiState.value.selectedClipId)
    }

    private fun saved(): ProjectDocument = repository.activeSession("p1")!!.document.value
}
