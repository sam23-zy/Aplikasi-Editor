package com.frameflow.studio.feature.editor.art

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.frameflow.studio.core.media.art.ArtFiles
import com.frameflow.studio.core.media.art.Backdrop
import com.frameflow.studio.core.model.AppSettings
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.EditorState
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.OwnedMedia
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.feature.editor.EditorEffect
import com.frameflow.studio.feature.editor.EditorMessage
import com.frameflow.studio.feature.editor.EditorTestRig
import com.frameflow.studio.feature.editor.EditorTool
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/** Background cards on the main track, and the colour behind clips that do not fill the frame. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BackgroundsTest : EditorTestRig() {

    @Test
    fun aCardGoesOnTheMainTrackAfterTheClipUnderThePlayhead() = runTest {
        settings.settings.value = AppSettings(photoDurationMs = 4_000)
        // c1 0–5 s, c2 5–8 s, c3 8–10 s; the playhead is in c2.
        repository.put(threeClips(EditorState(playheadUs = 6_000_000)))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.BACKGROUNDS)

        viewModel.addBackground(Backdrop.CORAL)

        val main = current().timeline.mainTrack!!.clips
        assertEquals(listOf("c1", "c2"), main.take(2).map { it.id })
        val card = main[2]
        assertEquals("c3", main[3].id)
        assertEquals(8_000_000, card.startUs, "after the clip under the playhead")
        assertEquals(4_000_000, card.durationUs, "as long as a photo is, from Settings")
        assertEquals(12_000_000, main[3].startUs, "the clips after it move along")
        val asset = current().asset(card.assetId)!!
        assertEquals("ff-bg:coral-1080x1920", asset.uri)
        assertEquals(MediaKind.IMAGE, asset.kind)
        assertEquals("Coral", asset.displayName)
        assertTrue(ArtFiles.file(directories.art, asset.uri).length() > 0, "its picture is drawn")
        assertEquals(card.id, viewModel.uiState.value.selectedClipId)
        assertEquals(EditorTool.BACKGROUNDS, viewModel.uiState.value.tool, "the panel stays open")
    }

    @Test
    fun aCardIsSizedToTheCanvas() = runTest {
        val wide = threeClips()
        repository.put(wide.copy(canvas = wide.canvas.copy(aspectRatio = AspectRatio.Landscape16x9)))
        val viewModel = viewModel()

        viewModel.addBackground(Backdrop.OCEAN)

        val card = current().timeline.mainTrack!!.clips.first { OwnedMedia.background(current().asset(it.assetId)!!.uri) != null }
        assertEquals("ff-bg:ocean-1920x1080", current().asset(card.assetId)!!.uri)
    }

    @Test
    fun theCanvasColourChangesInOneUndoStep() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        assertEquals(0xFF000000, viewModel.uiState.value.canvasArgb, "black to start")

        viewModel.setCanvasColor(0xFFF0715F)

        assertEquals(0xFFF0715F, current().canvas.backgroundArgb)
        assertEquals(0xFFF0715F, viewModel.uiState.value.canvasArgb)
        assertTrue(viewModel.uiState.value.canUndo)
        viewModel.undo()
        assertEquals(0xFF000000, current().canvas.backgroundArgb)
        assertEquals(0xFF000000, viewModel.uiState.value.canvasArgb)
        assertFalse(viewModel.uiState.value.canUndo, "one step")

        // A colour that shows through is not a canvas colour.
        viewModel.setCanvasColor(0x80F0715F)
        assertEquals(0xFF000000, current().canvas.backgroundArgb)
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun aCardThatCannotBeMadeSaysSo() = runTest {
        repository.put(threeClips())
        directories.art.parentFile!!.mkdirs()
        directories.art.writeText("a file where the folder should be")
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.addBackground(Backdrop.SUNSET)
            assertEquals(EditorEffect.ShowMessage(EditorMessage.ArtFailed), awaitItem())
        }
        assertEquals(listOf("c1", "c2", "c3"), current().timeline.mainTrack!!.clips.map { it.id })
        assertTrue(current().assets.none { OwnedMedia.isArt(it.uri) })
        assertFalse(viewModel.uiState.value.canUndo, "nothing changed")
    }

    private fun current(): ProjectDocument = repository.activeSession("p1")!!.document.value
}
