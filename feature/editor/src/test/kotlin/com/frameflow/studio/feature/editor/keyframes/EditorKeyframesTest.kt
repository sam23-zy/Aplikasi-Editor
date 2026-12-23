package com.frameflow.studio.feature.editor.keyframes

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.Easing
import com.frameflow.studio.core.model.EditorState
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.MAX_KEYFRAMES
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.TextClip
import com.frameflow.studio.core.model.addAudio
import com.frameflow.studio.core.model.addOverlay
import com.frameflow.studio.core.model.addText
import com.frameflow.studio.core.model.setItemPlacement
import com.frameflow.studio.core.model.toggleKeyframe
import com.frameflow.studio.core.model.withEditorState
import com.frameflow.studio.feature.editor.EditorTestRig
import com.frameflow.studio.feature.editor.EditorTool
import com.frameflow.studio.feature.editor.EditorViewModel
import com.frameflow.studio.feature.editor.text.titleOf
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class EditorKeyframesTest : EditorTestRig() {
    @Test
    fun keyframesUi_onlyWithTheSelectionUnderThePlayhead() = runTest {
        val document = threeClips(EditorState(playheadUs = 1_000_000, selectedClipId = "c1"))
            .addAudio(song(1, seconds = 4), atUs = 0, newId = "m1", newTrackId = { "a1" }, nowMillis = 1)
        repository.put(document)
        val viewModel = viewModel()
        assertEquals(KeyframesUi("c1", timesUs = emptyList(), atPlayhead = null, canToggle = true), viewModel.uiState.value.keyframes)

        viewModel.scrubTo(6_000_000)
        viewModel.endScrub()
        assertNull(viewModel.uiState.value.keyframes, "the playhead is in c2")

        viewModel.selectClip("c2")
        assertEquals("c2", viewModel.uiState.value.keyframes?.itemId)

        viewModel.scrubTo(1_000_000)
        viewModel.endScrub()
        viewModel.selectClip("m1")
        assertNull(viewModel.uiState.value.keyframes, "a sound has no placement")

        viewModel.selectClip(null)
        assertNull(viewModel.uiState.value.keyframes)
    }

    @Test
    fun toggleKeyframe_addsThenRemovesAsTwoUndoSteps() = runTest {
        repository.put(threeClips(EditorState(playheadUs = 1_000_000, selectedClipId = "c1")))
        val viewModel = viewModel()

        viewModel.toggleKeyframe()
        assertEquals(listOf(1_000_000L), viewModel.uiState.value.keyframes!!.timesUs)
        assertEquals(Easing.SMOOTH, viewModel.uiState.value.keyframes!!.atPlayhead)
        assertEquals(listOf(1_000_000L), viewModel.uiState.value.keyframeTimesUs, "the timeline shows it")

        viewModel.toggleKeyframe()
        assertEquals(emptyList(), viewModel.uiState.value.keyframes!!.timesUs)
        assertNull(viewModel.uiState.value.keyframes!!.atPlayhead)

        viewModel.undo()
        assertEquals(listOf(1_000_000L), viewModel.uiState.value.keyframes!!.timesUs)
        viewModel.undo()
        assertEquals(emptyList(), viewModel.uiState.value.keyframes!!.timesUs)
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun timelineKeepsTheDiamondsWhereverThePlayheadIs() = runTest {
        repository.put(threeClips(EditorState(playheadUs = 1_000_000, selectedClipId = "c1")).toggleKeyframe("c1", 2_000_000, nowMillis = 1))
        val viewModel = viewModel()

        viewModel.scrubTo(7_000_000)
        viewModel.endScrub()

        assertNull(viewModel.uiState.value.keyframes)
        assertEquals(listOf(2_000_000L), viewModel.uiState.value.keyframeTimesUs, "so a tap on one can go back to it")
    }

    @Test
    fun easing_isSetOnTheKeyframeAtThePlayhead() = runTest {
        repository.put(threeClips(EditorState(playheadUs = 1_000_000, selectedClipId = "c1")))
        val viewModel = viewModel()
        viewModel.toggleKeyframe()

        viewModel.setKeyframeEasing(Easing.LINEAR)

        assertEquals(Easing.LINEAR, viewModel.uiState.value.keyframes!!.atPlayhead)
        assertEquals(Easing.LINEAR, viewModel.mainClip("c1").keyframes.single().easing)
        viewModel.undo()
        assertEquals(Easing.SMOOTH, viewModel.uiState.value.keyframes!!.atPlayhead)
    }

    @Test
    fun atTheLimitOnlyAKeyframeAtThePlayheadCanBeTakenAway() = runTest {
        var document = threeClips(EditorState(playheadUs = 4_950_000, selectedClipId = "c1"))
        repeat(MAX_KEYFRAMES) { document = document.toggleKeyframe("c1", it * 100_000L, nowMillis = 1) }
        repository.put(document)
        val viewModel = viewModel()
        assertFalse(viewModel.uiState.value.keyframes!!.canToggle)

        viewModel.scrubTo(4_900_000)
        viewModel.endScrub()

        assertTrue(viewModel.uiState.value.keyframes!!.canToggle)
    }

    @Test
    fun movingATitleWithKeyframesSetsTheOneAtThePlayhead() = runTest {
        repository.put(
            withTitle(EditorState(playheadUs = 3_000_000, selectedClipId = "t1"))
                .toggleKeyframe("t1", 1_000_000, nowMillis = 1)
                .toggleKeyframe("t1", 3_000_000, nowMillis = 1),
        )
        val viewModel = viewModel()
        val moved = LayerPlacement(centerX = 0.3f, centerY = 0.7f)

        viewModel.moveItemStart("t1")
        assertTrue(viewModel.uiState.value.stillTexts.single().shown, "the stage draws it while it moves")
        viewModel.setPlacement("t1", moved)

        val title = viewModel.document().titleOf("t1")!!
        assertEquals(listOf(0L, 2_000_000L), title.keyframes.map { it.atUs }, "times since the title starts")
        assertEquals(listOf(LayerPlacement(), moved), title.keyframes.map { it.placement })
        assertEquals(LayerPlacement(), title.placement, "its own placement waits for when it has no keyframes")
        viewModel.undo()
        assertEquals(LayerPlacement(), viewModel.document().titleOf("t1")!!.keyframes.last().placement)
    }

    @Test
    fun titleStillIsDrawnSharpAtTheLargestSizeItsKeyframesReach() = runTest {
        repository.put(
            withTitle(EditorState(playheadUs = 1_000_000, selectedClipId = "t1"))
                .toggleKeyframe("t1", 1_000_000, nowMillis = 1)
                .setItemPlacement("t1", LayerPlacement(scale = 2.5f), 3_000_000, nowMillis = 1),
        )
        val viewModel = viewModel()

        assertEquals(2.5f, viewModel.uiState.value.stillTexts.single().renderScale, 0.01f)
    }

    @Test
    fun transform_isOfferedForMainVideoAndPhotoClips() = runTest {
        repository.put(withPhotoOverlay(EditorState(playheadUs = 3_000_000, selectedClipId = "c1")))
        val viewModel = viewModel()

        viewModel.openTool(EditorTool.TRANSFORM)
        assertEquals(EditorTool.TRANSFORM, viewModel.uiState.value.tool)

        viewModel.selectClip("p1")
        assertNull(viewModel.uiState.value.tool, "an overlay moves on the stage without it")
        viewModel.openTool(EditorTool.TRANSFORM)
        assertNull(viewModel.uiState.value.tool)
    }

    @Test
    fun transform_isOfferedForAMainPhoto_butNotOffline() = runTest {
        access.unreadable += videoUri(1)
        repository.put(project(video(1, seconds = 5), photo(2), editorState = EditorState(playheadUs = 6_000_000, selectedClipId = "c2")))
        val viewModel = viewModel()

        viewModel.openTool(EditorTool.TRANSFORM)
        assertEquals(EditorTool.TRANSFORM, viewModel.uiState.value.tool)

        viewModel.selectClip("c1")
        viewModel.openTool(EditorTool.TRANSFORM)
        assertNull(viewModel.uiState.value.tool, "its media cannot be opened")
    }

    @Test
    fun transformShowsTheClipsStillWhileTheFingersMoveIt() = runTest {
        repository.put(threeClips(EditorState(playheadUs = 1_000_000, selectedClipId = "c1")))
        stills.picture = { Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888) }
        val viewModel = viewModel()
        advanceTimeBy(SETTLED_MS)
        assertNull(viewModel.uiState.value.stageStill, "a main clip has no still outside Transform")
        assertTrue(stills.requests.isEmpty())

        viewModel.openTool(EditorTool.TRANSFORM)
        advanceTimeBy(SETTLED_MS)
        assertEquals(listOf("${videoUri(1)}@1000000"), stills.requests)
        assertEquals("c1", viewModel.uiState.value.stageStill?.clipId)
        assertFalse(viewModel.uiState.value.stageStill!!.shown, "the preview shows it")

        val builds = player.compositions.size
        viewModel.moveItemStart("c1")
        assertTrue(viewModel.uiState.value.stageStill!!.shown, "the stage draws it where the fingers put it")
        assertEquals(builds, player.compositions.size, "the preview is not rebuilt to start")

        player.readyOnLoad = false
        val moved = LayerPlacement(centerX = 0.4f, scale = 1.5f)
        viewModel.setPlacement("c1", moved)
        assertEquals(moved, viewModel.mainClip("c1").placement)
        assertEquals(moved, viewModel.uiState.value.stageStill!!.placement)
        assertTrue(viewModel.uiState.value.stageStill!!.shown, "until the rebuilt preview is ready")

        player.state.update { it.copy(ready = true) }

        assertFalse(viewModel.uiState.value.stageStill!!.shown)
    }

    @Test
    fun transformGesture_setsTheMainClipsPlacement() = runTest {
        repository.put(threeClips(EditorState(playheadUs = 1_000_000, selectedClipId = "c1")))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.TRANSFORM)

        viewModel.moveItemStart("c1")
        viewModel.setPlacement("c1", LayerPlacement(centerX = 0.6f, scale = 2f, rotationDegrees = 10f, opacity = 0.5f))

        assertEquals(LayerPlacement(centerX = 0.6f, scale = 2f, rotationDegrees = 10f), viewModel.mainClip("c1").placement, "a main clip stays opaque")
        viewModel.undo()
        assertEquals(LayerPlacement(), viewModel.mainClip("c1").placement)
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun transformWithKeyframesMakesAKenBurnsMove() = runTest {
        repository.put(threeClips(EditorState(playheadUs = 0, selectedClipId = "c1")).toggleKeyframe("c1", 0, nowMillis = 1))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.TRANSFORM)
        viewModel.scrubTo(4_000_000)
        viewModel.endScrub()

        viewModel.setPlacement("c1", LayerPlacement(scale = 1.5f))

        val keyframes = viewModel.mainClip("c1").keyframes
        assertEquals(listOf(0L, 4_000_000L), keyframes.map { it.atUs })
        assertEquals(listOf(1f, 1.5f), keyframes.map { it.placement.scale })
        assertEquals(listOf(0L, 4_000_000L), viewModel.uiState.value.keyframeTimesUs)
    }

    @Test
    fun transformReset_restoresTheDefault() = runTest {
        repository.put(threeClips(EditorState(playheadUs = 1_000_000, selectedClipId = "c1")))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.TRANSFORM)
        viewModel.setPlacement("c1", LayerPlacement(scale = 2f))

        // What the panel's Reset does.
        viewModel.setPlacement("c1", LayerPlacement())

        assertEquals(LayerPlacement(), viewModel.mainClip("c1").placement)
        viewModel.undo()
        assertEquals(2f, viewModel.mainClip("c1").placement.scale)
    }

    @Test
    fun movingAMainClipNeedsTransform() = runTest {
        repository.put(threeClips(EditorState(playheadUs = 1_000_000, selectedClipId = "c1")))
        val viewModel = viewModel()
        viewModel.togglePlay()

        viewModel.moveItemStart("c1")

        assertTrue(player.state.value.isPlaying, "nothing moves it outside Transform")
        assertNull(viewModel.uiState.value.stageStill)
    }

    private fun EditorViewModel.document(): ProjectDocument = repository.activeSession("p1")!!.document.value

    private fun EditorViewModel.mainClip(id: String): Clip = document().timeline.clips.single { it.id == id }

    /** Three clips (10 s) and title t1 from 1 s to 4 s. */
    private fun withTitle(editorState: EditorState): ProjectDocument =
        threeClips().addText(TextClip("t1", 1_000_000, 3_000_000, "Hello"), { "x1" }, nowMillis = 1).withEditorState(editorState)

    private fun photo(n: Int) = MediaAsset("i$n", "content://media/external/images/media/$n", MediaKind.IMAGE, "IMG_$n.jpg", width = 1600, height = 900)

    /** Three clips (10 s) and photo p1 over them from 2 s to 5 s. */
    private fun withPhotoOverlay(editorState: EditorState): ProjectDocument =
        threeClips().addOverlay(photo(20), atUs = 2_000_000, newId = "p1", newTrackId = { "ov1" }, nowMillis = 1).withEditorState(editorState)

    private companion object {
        /** Past the 150 ms the playhead settles for. */
        const val SETTLED_MS = 200L
    }
}
