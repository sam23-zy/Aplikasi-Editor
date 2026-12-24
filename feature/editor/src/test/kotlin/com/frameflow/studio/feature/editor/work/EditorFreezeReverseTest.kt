package com.frameflow.studio.feature.editor.work

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.frameflow.studio.core.media.edit.FreezeException
import com.frameflow.studio.core.media.edit.ReverseException
import com.frameflow.studio.core.model.EditorState
import com.frameflow.studio.core.model.FREEZE_US
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ReverseSource
import com.frameflow.studio.core.model.Transition
import com.frameflow.studio.core.model.TransitionKind
import com.frameflow.studio.core.model.addOverlay
import com.frameflow.studio.core.model.reverseClip
import com.frameflow.studio.core.model.setTransition
import com.frameflow.studio.feature.editor.EditorEffect
import com.frameflow.studio.feature.editor.EditorMessage
import com.frameflow.studio.feature.editor.EditorTestRig
import com.frameflow.studio.feature.editor.EditorTool
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class EditorFreezeReverseTest : EditorTestRig() {
    @Test
    fun freeze_insertsTheStillAtThePlayhead() = runTest {
        repository.put(threeClips(EditorState(playheadUs = 2_000_000, selectedClipId = "c1")))
        val viewModel = viewModel()
        val (assetId, stillId, splitId) = List(3) { "n${nextId + 1 + it}" }
        assertTrue(viewModel.uiState.value.canFreeze)

        viewModel.freeze()

        assertEquals(listOf("a1@2000000"), frameStills.requests, "the frame the playhead shows")
        assertEquals(listOf("c1", stillId, splitId, "c2", "c3"), viewModel.clipIds())
        val still = saved().timeline.clips.single { it.id == stillId }
        assertEquals(assetId, still.assetId)
        assertEquals(2_000_000L, still.startUs)
        assertEquals(FREEZE_US, still.durationUs)
        assertEquals(MediaKind.IMAGE, saved().asset(assetId)?.kind)
        assertEquals("ff-project:freeze-$assetId.png", saved().asset(assetId)?.uri)
        assertEquals(stillId, viewModel.uiState.value.selectedClipId, "the still is selected, to be seen")
        assertNull(viewModel.uiState.value.work)
    }

    @Test
    fun failedFreeze_saysSoAndChangesNothing() = runTest {
        val document = threeClips(EditorState(playheadUs = 2_000_000, selectedClipId = "c1"))
        repository.put(document)
        val viewModel = viewModel()
        frameStills.failure = FreezeException(FreezeException.Reason.NO_SPACE)

        viewModel.effects.test {
            viewModel.freeze()
            assertEquals(EditorEffect.ShowMessage(EditorMessage.FreezeFailed(FreezeException.Reason.NO_SPACE)), awaitItem())
        }

        assertEquals(document.timeline, saved().timeline)
        assertEquals(document.assets, saved().assets)
        assertFalse(viewModel.uiState.value.canUndo)
        assertNull(viewModel.uiState.value.work)
    }

    @Test
    fun reverse_showsProgressAndUsesTheCopy() = runTest {
        repository.put(threeClips(EditorState(playheadUs = 6_000_000, selectedClipId = "c2")))
        val viewModel = viewModel()
        val copyId = "n${nextId + 1}"
        reverser.steps = listOf(0f, 0.4f)
        val hold = CompletableDeferred<Unit>().also { reverser.hold = it }
        viewModel.togglePlay()

        viewModel.reverse()

        assertEquals(EditorWork.Reversing(0.4f), viewModel.uiState.value.work)
        assertFalse(viewModel.uiState.value.preview.isPlaying, "the preview waits")
        assertEquals(listOf("a2:0-3000000"), reverser.requests, "the trimmed source")

        hold.complete(Unit)

        assertNull(viewModel.uiState.value.work)
        val reversed = saved().timeline.clips.single { it.id == "c2" }
        assertEquals(copyId, reversed.assetId)
        assertEquals(ReverseSource("a2", 0, 3_000_000), reversed.reversedFrom)
        assertEquals("ff-project:reverse-a2-0-3000000.mp4", saved().asset(copyId)?.uri)
        assertEquals(3_000_000L, reversed.durationUs, "the same length")
    }

    @Test
    fun cancellingReverse_keepsTheClip() = runTest {
        repository.put(threeClips(EditorState(playheadUs = 6_000_000, selectedClipId = "c2")))
        val viewModel = viewModel()
        reverser.hold = CompletableDeferred()
        viewModel.reverse()

        viewModel.cancelWork()

        assertNull(viewModel.uiState.value.work)
        assertEquals(1, reverser.cancelled, "the render is stopped")
        assertEquals("a2", saved().timeline.clips.single { it.id == "c2" }.assetId)
        assertFalse(viewModel.uiState.value.canUndo)

        reverser.hold = null
        viewModel.reverse()

        assertTrue(saved().timeline.clips.single { it.id == "c2" }.reversedFrom != null, "it can be reversed after all")
    }

    @Test
    fun reverseAgain_restoresWithoutRendering() = runTest {
        val copy = MediaAsset("r1", "ff-project:reverse-a2-0-3000000.mp4", MediaKind.VIDEO, "reverse-a2-0-3000000.mp4", durationUs = 3_000_000, width = 1920, height = 1080)
        repository.put(threeClips(EditorState(playheadUs = 6_000_000, selectedClipId = "c2")).reverseClip("c2", copy, nowMillis = 2))
        val viewModel = viewModel()
        assertTrue(viewModel.uiState.value.canReverse)

        viewModel.reverse()

        assertEquals(emptyList(), reverser.requests, "nothing is rendered")
        assertNull(viewModel.uiState.value.work)
        val restored = saved().timeline.clips.single { it.id == "c2" }
        assertEquals("a2", restored.assetId)
        assertNull(restored.reversedFrom)

        viewModel.undo()

        assertEquals("r1", saved().timeline.clips.single { it.id == "c2" }.assetId, "one undo step")
    }

    @Test
    fun reverseOfAnHdrClip_saysWhy() = runTest {
        repository.put(threeClips(EditorState(playheadUs = 6_000_000, selectedClipId = "c2")))
        val viewModel = viewModel()

        viewModel.effects.test {
            reverser.failure = ReverseException(ReverseException.Reason.HDR)
            viewModel.reverse()
            assertEquals(EditorEffect.ShowMessage(EditorMessage.ReverseHdr), awaitItem())

            reverser.failure = ReverseException(ReverseException.Reason.ENCODER)
            viewModel.reverse()
            assertEquals(EditorEffect.ShowMessage(EditorMessage.ReverseFailed(ReverseException.Reason.ENCODER)), awaitItem())
        }

        assertEquals("a2", saved().timeline.clips.single { it.id == "c2" }.assetId)
        assertFalse(viewModel.uiState.value.canUndo)
        assertNull(viewModel.uiState.value.work)
    }

    @Test
    fun workLocksTheTools() = runTest {
        repository.put(threeClips(EditorState(playheadUs = 2_000_000, selectedClipId = "c1")))
        val viewModel = viewModel()
        val hold = CompletableDeferred<Unit>().also { frameStills.hold = it }

        viewModel.freeze()

        assertEquals(EditorWork.Freezing, viewModel.uiState.value.work)
        viewModel.openTool(EditorTool.SPEED)
        viewModel.split()
        viewModel.togglePlay()
        viewModel.selectClip("c2")
        viewModel.scrubTo(500_000)
        viewModel.reverse()
        viewModel.freeze()
        assertNull(viewModel.uiState.value.tool)
        assertEquals(listOf("c1", "c2", "c3"), viewModel.clipIds())
        assertFalse(viewModel.uiState.value.preview.isPlaying)
        assertEquals("c1", viewModel.uiState.value.selectedClipId)
        assertEquals(2_000_000L, viewModel.uiState.value.playheadUs)
        assertEquals(emptyList(), reverser.requests)
        assertEquals(1, frameStills.requests.size, "one freeze at a time")

        hold.complete(Unit)

        assertNull(viewModel.uiState.value.work)
        assertEquals(5, viewModel.clipIds().size)
        viewModel.openTool(EditorTool.EFFECTS)
        assertEquals(EditorTool.EFFECTS, viewModel.uiState.value.tool, "the tools work again")
    }

    @Test
    fun freezeAndReverse_areOneUndoStepEach() = runTest {
        repository.put(threeClips(EditorState(playheadUs = 2_000_000, selectedClipId = "c1")))
        val viewModel = viewModel()

        viewModel.freeze()
        viewModel.selectClip("c2")
        viewModel.reverse()

        assertEquals(5, viewModel.clipIds().size)
        assertTrue(saved().timeline.clips.single { it.id == "c2" }.reversedFrom != null)
        viewModel.undo()
        assertNull(saved().timeline.clips.single { it.id == "c2" }.reversedFrom)
        assertEquals(5, viewModel.clipIds().size, "the freeze is its own step")
        viewModel.undo()
        assertEquals(listOf("c1", "c2", "c3"), viewModel.clipIds())
        assertEquals(5_000_000L, viewModel.clip("c1").durationUs)
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun freezeAndReverseWaitOutsideTransitions() = runTest {
        // c1 0–5 s and c2 4–7 s overlap from 4 s to 5 s; c3 7–9 s.
        val document = threeClips(EditorState(playheadUs = 4_500_000, selectedClipId = "c1"))
            .setTransition("c2", Transition(TransitionKind.DISSOLVE, 1_000_000), nowMillis = 2)
        repository.put(document)
        val viewModel = viewModel()

        assertFalse(viewModel.uiState.value.canFreeze, "inside the overlap")
        assertFalse(viewModel.uiState.value.canReverse)
        viewModel.freeze()
        viewModel.reverse()
        assertEquals(emptyList(), frameStills.requests)
        assertEquals(emptyList(), reverser.requests)

        viewModel.scrubTo(2_000_000)
        assertTrue(viewModel.uiState.value.canFreeze)
        assertTrue(viewModel.uiState.value.canReverse)

        viewModel.scrubTo(4_500_000)
        viewModel.selectClip("c3")
        assertFalse(viewModel.uiState.value.canFreeze, "the playhead is not in c3")
        assertTrue(viewModel.uiState.value.canReverse, "the overlap is not c3's")
    }

    @Test
    fun longVideosCannotBeReversed() = runTest {
        val long = video(4, seconds = 61)
        repository.put(project(long, editorState = EditorState(playheadUs = 1_000_000, selectedClipId = "c1")))
        val viewModel = viewModel()

        assertFalse(viewModel.uiState.value.canReverse, "over 60 s of source")
        viewModel.reverse()
        assertEquals(emptyList(), reverser.requests)
    }

    @Test
    fun mediaTheProjectMadeOpensFromItsFolder() = runTest {
        repository.put(withOverlay(EditorState(playheadUs = 2_000_000, selectedClipId = "c1")))
        val viewModel = viewModel()

        viewModel.freeze()

        val still = viewModel.uiState.value.clips.single { it.kind == MediaKind.IMAGE }
        assertEquals(locator.uriOf(still.asset, "p1"), still.uri, "the filmstrip and Crop open the file")
        assertTrue(still.uri.startsWith("file:"), still.uri)
        viewModel.openTool(EditorTool.FILTERS)
        assertEquals(listOf("photo:${still.uri}"), pictures.requests, "so do the looks")

        viewModel.openTool(null)
        viewModel.selectClip("o1")
        viewModel.reverse()
        val overlay = assertNotNull(viewModel.uiState.value.toolClip)
        assertEquals("ff-project:reverse-a9-0-3000000.mp4", overlay.asset.uri)
        assertEquals(locator.uriOf(overlay.asset, "p1"), overlay.uri)
    }

    /** Three clips, and video a9 (3 s) over them from 1 s as o1. */
    private fun withOverlay(editorState: EditorState): ProjectDocument =
        threeClips(editorState).addOverlay(video(9, seconds = 3), atUs = 1_000_000, newId = "o1", newTrackId = { "ov1" }, nowMillis = 1)

    private fun saved(): ProjectDocument = repository.activeSession("p1")!!.document.value
}
