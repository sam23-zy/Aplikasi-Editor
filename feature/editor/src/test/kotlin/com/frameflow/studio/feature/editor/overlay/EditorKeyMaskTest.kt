package com.frameflow.studio.feature.editor.overlay

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.model.ChromaKey
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.EditorState
import com.frameflow.studio.core.model.LayerMask
import com.frameflow.studio.core.model.MaskShape
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.addOverlay
import com.frameflow.studio.core.model.setClipChromaKey
import com.frameflow.studio.core.model.withEditorState
import com.frameflow.studio.feature.editor.EditorTestRig
import com.frameflow.studio.feature.editor.EditorTool
import com.frameflow.studio.feature.editor.EditorViewModel
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class EditorKeyMaskTest : EditorTestRig() {
    @Test
    fun eyedropperPicksTheStillsColour() = runTest {
        val viewModel = picking(key = ChromaKey(strength = 0.7f))
        val still = viewModel.uiState.value.stageStill!!
        val right = still.picture.getPixel(still.picture.width * 3 / 4, still.picture.height / 2)

        viewModel.pickKeyColourAt(0.75f, 0.5f)

        assertEquals(ChromaKey(colorArgb = right, strength = 0.7f), viewModel.overlay("p1").chromaKey, "the colour under the tap, the rest kept")
        assertEquals(Color.rgb(30, 60, 220), right, "the right half's colour")
        assertFalse(viewModel.uiState.value.pickingKeyColour, "one pick ends picking")

        viewModel.undo()

        assertEquals(ChromaKey(strength = 0.7f), viewModel.overlay("p1").chromaKey, "one undo step")
    }

    @Test
    fun tapOutsideTheOverlayPicksNothing() = runTest {
        val viewModel = picking(key = ChromaKey())

        viewModel.pickKeyColourAt(1.2f, 0.5f)
        viewModel.pickKeyColourAt(0.5f, -0.1f)

        assertEquals(ChromaKey(), viewModel.overlay("p1").chromaKey)
        assertTrue(viewModel.uiState.value.pickingKeyColour, "still picking")
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun aClearPartOfThePicturePicksNothing() = runTest {
        val viewModel = picking(key = ChromaKey(), picture = { Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888) })

        viewModel.pickKeyColourAt(0.5f, 0.5f)

        assertEquals(ChromaKey(), viewModel.overlay("p1").chromaKey)
        assertTrue(viewModel.uiState.value.pickingKeyColour)
    }

    @Test
    fun pickingNeedsTheChromaKeyPanelAndAKey() = runTest {
        repository.put(withPhotoOverlay(EditorState(playheadUs = 3_000_000, selectedClipId = "p1")))
        val viewModel = viewModel()

        viewModel.pickKeyColour(true)
        assertFalse(viewModel.uiState.value.pickingKeyColour, "no panel")

        viewModel.openTool(EditorTool.CHROMA_KEY)
        viewModel.pickKeyColour(true)
        assertFalse(viewModel.uiState.value.pickingKeyColour, "no key to pick for")

        viewModel.setChromaKey("p1", ChromaKey())
        viewModel.pickKeyColour(true)
        assertTrue(viewModel.uiState.value.pickingKeyColour)

        viewModel.pickKeyColour(false)
        assertFalse(viewModel.uiState.value.pickingKeyColour, "the button again stops it")
    }

    @Test
    fun pickingEndsWithThePanelOrTheKey() = runTest {
        val viewModel = picking(key = ChromaKey())

        viewModel.openTool(null)

        assertFalse(viewModel.uiState.value.pickingKeyColour, "closing the panel stops it")

        viewModel.openTool(EditorTool.CHROMA_KEY)
        assertFalse(viewModel.uiState.value.pickingKeyColour, "and it does not come back")
        viewModel.pickKeyColour(true)
        viewModel.setChromaKey("p1", null)

        assertFalse(viewModel.uiState.value.pickingKeyColour, "switching the key off stops it")
    }

    @Test
    fun pickingStopsPlaybackForTheStill() = runTest {
        repository.put(withPhotoOverlay(EditorState(playheadUs = 3_000_000, selectedClipId = "p1")).setClipChromaKey("p1", ChromaKey(), nowMillis = 2))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.CHROMA_KEY)
        viewModel.togglePlay()
        assertTrue(viewModel.uiState.value.preview.isPlaying)

        viewModel.pickKeyColour(true)

        assertFalse(viewModel.uiState.value.preview.isPlaying)
    }

    @Test
    fun maskPanelStopsPlaybackForTheStill() = runTest {
        repository.put(withPhotoOverlay(EditorState(playheadUs = 3_000_000, selectedClipId = "p1")))
        val viewModel = viewModel()
        viewModel.togglePlay()

        viewModel.openTool(EditorTool.MASK)

        assertEquals(EditorTool.MASK, viewModel.uiState.value.tool)
        assertFalse(viewModel.uiState.value.preview.isPlaying)
    }

    @Test
    fun keyAndMaskAreOneUndoStepEach() = runTest {
        repository.put(withPhotoOverlay(EditorState(playheadUs = 3_000_000, selectedClipId = "p1")))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.CHROMA_KEY)

        viewModel.setChromaKey("p1", ChromaKey(spill = 0.8f))
        viewModel.openTool(EditorTool.MASK)
        viewModel.setMask("p1", LayerMask(MaskShape.CIRCLE))
        viewModel.setMask("p1", LayerMask(MaskShape.CIRCLE, centerX = 0.3f))

        assertEquals(LayerMask(MaskShape.CIRCLE, centerX = 0.3f), viewModel.overlay("p1").mask)
        viewModel.undo()
        assertEquals(LayerMask(MaskShape.CIRCLE), viewModel.overlay("p1").mask, "the centre's move is its own step")
        viewModel.undo()
        assertNull(viewModel.overlay("p1").mask)
        assertEquals(ChromaKey(spill = 0.8f), viewModel.overlay("p1").chromaKey)
        viewModel.undo()
        assertNull(viewModel.overlay("p1").chromaKey)
    }

    @Test
    fun overlayRowsOfferChromaKeyAndMaskAfterOpacity_andOnlyForOverlays() = runTest {
        repository.put(withPhotoOverlay(EditorState(playheadUs = 3_000_000, selectedClipId = "c1")))
        val viewModel = viewModel()

        viewModel.openTool(EditorTool.CHROMA_KEY)
        assertNull(viewModel.uiState.value.tool, "a main clip fills the frame: nothing to key it over")
        viewModel.openTool(EditorTool.MASK)
        assertNull(viewModel.uiState.value.tool)
        viewModel.setChromaKey("c1", ChromaKey())
        assertFalse(viewModel.uiState.value.canUndo, "nor is it keyed another way")

        viewModel.selectClip("p1")
        viewModel.openTool(EditorTool.CHROMA_KEY)
        assertEquals(EditorTool.CHROMA_KEY, viewModel.uiState.value.tool)
        viewModel.openTool(EditorTool.MASK)
        assertEquals(EditorTool.MASK, viewModel.uiState.value.tool)
    }

    /**
     * Photo p1 over the main clips, keyed with [key], its Chroma key panel open and the eyedropper
     * on, with its still loaded: [picture] by default is red on its left half and blue on its right.
     */
    private suspend fun TestScope.picking(key: ChromaKey, picture: () -> Bitmap = ::halves): EditorViewModel {
        repository.put(withPhotoOverlay(EditorState(playheadUs = 3_000_000, selectedClipId = "p1")).setClipChromaKey("p1", key, nowMillis = 2))
        stills.picture = picture
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.CHROMA_KEY)
        viewModel.pickKeyColour(true)
        advanceTimeBy(SETTLED_MS)
        assertTrue(viewModel.uiState.value.pickingKeyColour)
        assertEquals("p1", viewModel.uiState.value.stageStill?.clipId)
        return viewModel
    }

    private fun halves(): Bitmap = Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888).apply {
        for (y in 0 until height) {
            for (x in 0 until width) setPixel(x, y, if (x < width / 2) Color.rgb(220, 30, 40) else Color.rgb(30, 60, 220))
        }
    }

    private fun photo(n: Int) = MediaAsset("i$n", "content://media/external/images/media/$n", MediaKind.IMAGE, "IMG_$n.jpg", width = 1600, height = 900)

    /** Three clips (10 s) and photo p1 over them from 2 s to 5 s. */
    private fun withPhotoOverlay(editorState: EditorState): ProjectDocument =
        threeClips().addOverlay(photo(20), atUs = 2_000_000, newId = "p1", newTrackId = { "ov1" }, nowMillis = 1).withEditorState(editorState)

    private fun EditorViewModel.overlay(id: String): Clip =
        repository.activeSession("p1")!!.document.value.timeline.clips.single { it.id == id }

    private companion object {
        /** Past the 150 ms the playhead settles for. */
        const val SETTLED_MS = 200L
    }
}
