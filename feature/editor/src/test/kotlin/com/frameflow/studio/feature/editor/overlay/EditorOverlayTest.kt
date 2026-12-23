package com.frameflow.studio.feature.editor.overlay

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.model.Adjustments
import com.frameflow.studio.core.model.ChromaKey
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.CropRect
import com.frameflow.studio.core.model.DEFAULT_OVERLAY_PLACEMENT
import com.frameflow.studio.core.model.EditorState
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.addOverlay
import com.frameflow.studio.core.model.setClipChromaKey
import com.frameflow.studio.core.model.setClipGrade
import com.frameflow.studio.core.model.toggleKeyframe
import com.frameflow.studio.core.model.withEditorState
import com.frameflow.studio.feature.editor.EditorTestRig
import com.frameflow.studio.feature.editor.EditorTool
import com.frameflow.studio.feature.editor.EditorViewModel
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class EditorOverlayTest : EditorTestRig() {
    @Test
    fun stillIsLoadedForTheSelectedOverlayAtThePlayhead() = runTest {
        repository.put(withVideoOverlay(EditorState(playheadUs = 7_000_000, selectedClipId = "v1")))
        stills.picture = { Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888) }
        val viewModel = viewModel()
        assertNull(viewModel.uiState.value.overlayStill, "the playhead settles first")

        advanceTimeBy(SETTLED_MS)

        assertEquals(listOf("${videoUri(21)}@1000000"), stills.requests, "its source 1 s in, where the playhead is")
        val still = viewModel.uiState.value.overlayStill!!
        assertEquals("v1", still.clipId)
        assertEquals(DEFAULT_OVERLAY_PLACEMENT, still.placement)
        assertFalse(still.shown, "the preview draws it")

        viewModel.scrubTo(2_000_000)
        viewModel.endScrub()
        advanceTimeBy(SETTLED_MS)

        assertNull(viewModel.uiState.value.overlayStill, "nothing to frame where it is not")
    }

    @Test
    fun noStillWhilePlaying() = runTest {
        repository.put(withVideoOverlay(EditorState(playheadUs = 7_000_000, selectedClipId = "v1")))
        stills.picture = { Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888) }
        val viewModel = viewModel()
        viewModel.togglePlay()

        advanceTimeBy(SETTLED_MS)

        assertNull(viewModel.uiState.value.overlayStill)
        assertTrue(stills.requests.isEmpty())
    }

    @Test
    fun stillIsColouredAsThePreviewShowsIt() = runTest {
        val document = withPhotoOverlay(EditorState(playheadUs = 3_000_000, selectedClipId = "p1"))
            .setClipGrade("p1", ColorGrade(adjustments = Adjustments(brightness = 0.5f)), nowMillis = 2)
        repository.put(document)
        stills.picture = { Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply { setPixel(0, 0, Color.rgb(100, 100, 100)) } }
        val viewModel = viewModel()

        advanceTimeBy(SETTLED_MS)

        val still = viewModel.uiState.value.overlayStill!!
        assertTrue(Color.red(still.picture.getPixel(0, 0)) > 100, "brightened, as the preview colours it")
        assertTrue(Color.red(still.shownPicture.getPixel(0, 0)) > 100)
    }

    @Test
    fun stillIsKeyedForTheStageButNotForTheEyedropper() = runTest {
        repository.put(withPhotoOverlay(EditorState(playheadUs = 3_000_000, selectedClipId = "p1")).setClipChromaKey("p1", ChromaKey(), nowMillis = 2))
        stills.picture = {
            Bitmap.createBitmap(2, 1, Bitmap.Config.ARGB_8888).apply {
                setPixel(0, 0, Color.RED)
                setPixel(1, 0, ChromaKey.DEFAULT_COLOR)
            }
        }
        val viewModel = viewModel()

        advanceTimeBy(SETTLED_MS)

        val still = viewModel.uiState.value.overlayStill!!
        assertEquals(255, Color.alpha(still.picture.getPixel(1, 0)), "the eyedropper reads the picture before its key")
        assertEquals(0, Color.alpha(still.shownPicture.getPixel(1, 0)), "the stage shows it keyed")
        assertEquals(255, Color.alpha(still.shownPicture.getPixel(0, 0)))
    }

    @Test
    fun movingAnOverlayLeavesItOutUntilRelease() = runTest {
        repository.put(withPhotoOverlay(EditorState(playheadUs = 3_000_000, selectedClipId = "p1")))
        stills.picture = { Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888) }
        val viewModel = viewModel()
        advanceTimeBy(SETTLED_MS)
        // Layered: the clock, the main track and the overlay lane.
        assertEquals(3, player.compositions.last()!!.sequences.size)

        viewModel.moveItemStart("p1")

        assertEquals(1, player.compositions.last()!!.sequences.size, "the stage draws it while it moves: the main track alone")
        assertTrue(viewModel.uiState.value.overlayStill!!.shown)
        val moved = LayerPlacement(centerX = 0.3f, centerY = 0.6f, scale = 0.8f, rotationDegrees = 15f)
        viewModel.setPlacement("p1", moved)

        assertEquals(moved, viewModel.overlay("p1").placement)
        assertEquals(3, player.compositions.last()!!.sequences.size, "back in the preview")
        assertEquals(moved, viewModel.uiState.value.overlayStill!!.placement)
        viewModel.undo()
        assertEquals(DEFAULT_OVERLAY_PLACEMENT, viewModel.overlay("p1").placement)
        assertFalse(viewModel.uiState.value.canUndo, "one move, one step")
    }

    @Test
    fun overlayMoveWithKeyframesSetsTheOneAtThePlayhead() = runTest {
        val keyed = withPhotoOverlay(EditorState(playheadUs = 4_000_000, selectedClipId = "p1"))
            .toggleKeyframe("p1", 2_000_000, nowMillis = 2)
            .toggleKeyframe("p1", 4_000_000, nowMillis = 2)
        repository.put(keyed)
        val viewModel = viewModel()
        val moved = LayerPlacement(centerX = 0.2f, scale = 0.7f)

        viewModel.moveItemStart("p1")
        viewModel.setPlacement("p1", moved)

        val clip = viewModel.overlay("p1")
        assertEquals(listOf(0L, 2_000_000L), clip.keyframes.map { it.atUs })
        assertEquals(listOf(DEFAULT_OVERLAY_PLACEMENT, moved), clip.keyframes.map { it.placement })
        assertEquals(DEFAULT_OVERLAY_PLACEMENT, clip.placement, "its own placement stays")
    }

    @Test
    fun opacityIsOneUndoStep() = runTest {
        repository.put(withPhotoOverlay(EditorState(playheadUs = 3_000_000, selectedClipId = "p1")))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.OPACITY)
        assertEquals(EditorTool.OPACITY, viewModel.uiState.value.tool)

        viewModel.setOpacity("p1", 0.4f)

        assertEquals(0.4f, viewModel.overlay("p1").placement.opacity)
        assertEquals(EditorTool.OPACITY, viewModel.uiState.value.tool, "the panel stays open")
        viewModel.undo()
        assertEquals(1f, viewModel.overlay("p1").placement.opacity)
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun overlay_cropAdjustAndFiltersActOnIt() = runTest {
        repository.put(withPhotoOverlay(EditorState(playheadUs = 3_000_000, selectedClipId = "p1")))
        val viewModel = viewModel()
        assertEquals("p1", viewModel.uiState.value.toolClip?.id)

        viewModel.openTool(EditorTool.CROP)
        assertEquals(EditorTool.CROP, viewModel.uiState.value.tool)
        val cropped = ClipTransform(crop = CropRect(0.1f, 0.1f, 0.9f, 0.9f))
        viewModel.setTransform("p1", cropped)
        viewModel.openTool(EditorTool.ADJUST)
        assertEquals(EditorTool.ADJUST, viewModel.uiState.value.tool)
        val graded = ColorGrade(adjustments = Adjustments(brightness = 0.2f))
        viewModel.setClipGrade("p1", graded)
        viewModel.openTool(EditorTool.FILTERS)
        assertEquals(EditorTool.FILTERS, viewModel.uiState.value.tool)

        assertEquals(cropped, viewModel.overlay("p1").transform)
        assertEquals(graded, viewModel.overlay("p1").grade)
        // Opacity is an overlay's: a main clip has none.
        viewModel.openTool(null)
        viewModel.selectClip("c1")
        viewModel.openTool(EditorTool.OPACITY)
        assertNull(viewModel.uiState.value.tool)
    }

    private fun photo(n: Int) = MediaAsset("i$n", "content://media/external/images/media/$n", MediaKind.IMAGE, "IMG_$n.jpg", width = 1600, height = 900)

    /** Three clips (10 s) and photo p1 over them from 2 s to 5 s. */
    private fun withPhotoOverlay(editorState: EditorState): ProjectDocument =
        threeClips().addOverlay(photo(20), atUs = 2_000_000, newId = "p1", newTrackId = { "ov1" }, nowMillis = 1).withEditorState(editorState)

    /** Three clips (10 s) and video v1 over them from 6 s to the end, from its start. */
    private fun withVideoOverlay(editorState: EditorState): ProjectDocument =
        threeClips().addOverlay(video(21, seconds = 6), atUs = 6_000_000, newId = "v1", newTrackId = { "ov1" }, nowMillis = 1)
            .withEditorState(editorState)

    private fun EditorViewModel.overlay(id: String): Clip =
        repository.activeSession("p1")!!.document.value.timeline.tracks.filter { it.kind == TrackKind.OVERLAY }.flatMap { it.clips }.single { it.id == id }

    private companion object {
        /** Past the 150 ms the playhead settles for. */
        const val SETTLED_MS = 200L
    }
}
