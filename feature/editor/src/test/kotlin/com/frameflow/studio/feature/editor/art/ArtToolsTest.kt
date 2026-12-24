package com.frameflow.studio.feature.editor.art

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.frameflow.studio.core.media.art.ArtFiles
import com.frameflow.studio.core.media.art.Backdrop
import com.frameflow.studio.core.media.art.FrameArt
import com.frameflow.studio.core.media.art.StickerArt
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.DEFAULT_OVERLAY_PLACEMENT
import com.frameflow.studio.core.model.EditorState
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.OVERLAY_PHOTO_US
import com.frameflow.studio.core.model.OwnedMedia
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ShapeKind
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.addOverlay
import com.frameflow.studio.feature.editor.EditorEffect
import com.frameflow.studio.feature.editor.EditorMessage
import com.frameflow.studio.feature.editor.EditorTestRig
import com.frameflow.studio.feature.editor.EditorTool
import com.frameflow.studio.feature.editor.ShapeChoice
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/** Stickers, shapes and frames: drawn on the phone, then added over the picture as overlays. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ArtToolsTest : EditorTestRig() {

    @Test
    fun aStickerGoesOverThePictureAtThePlayhead() = runTest {
        repository.put(threeClips(EditorState(playheadUs = 2_000_000)))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.STICKERS)

        viewModel.addSticker(StickerArt.HEART)

        val sticker = overlays().single()
        assertEquals(2_000_000, sticker.startUs)
        assertEquals(OVERLAY_PHOTO_US, sticker.durationUs, "3 s")
        assertEquals(DEFAULT_OVERLAY_PLACEMENT, sticker.placement, "centred, at half size")
        val asset = current().asset(sticker.assetId)!!
        assertEquals("ff-sticker:heart", asset.uri)
        assertEquals(MediaKind.IMAGE, asset.kind)
        assertEquals("Heart", asset.displayName)
        assertEquals(sticker.id, viewModel.uiState.value.selectedClipId, "selected, ready to move")
        assertEquals(EditorTool.STICKERS, viewModel.uiState.value.tool, "the panel stays open for more")
        assertTrue(ArtFiles.file(directories.art, asset.uri).length() > 0, "its picture is drawn")
    }

    @Test
    fun aShapeUsesTheChosenColourAndStyle() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        assertEquals(ShapeChoice(Backdrop.SNOW.topArgb, filled = true), viewModel.uiState.value.shape, "white and filled to start")

        viewModel.setShapeColor(Backdrop.CORAL.topArgb)
        viewModel.setShapeFilled(false)
        assertEquals(ShapeChoice(Backdrop.CORAL.topArgb, filled = false), viewModel.uiState.value.shape)
        viewModel.addShape(ShapeKind.STAR)

        val asset = current().asset(overlays().single().assetId)!!
        assertEquals("ff-shape:star-fff0715f-outline", asset.uri)
        assertEquals("Star", asset.displayName)

        // A colour that shows through is not a colour to draw with.
        viewModel.setShapeColor(0x80FFFFFF.toInt())
        assertEquals(Backdrop.CORAL.topArgb, viewModel.uiState.value.shape.argb)
    }

    @Test
    fun aFrameCoversThePictureToTheEnd() = runTest {
        repository.put(threeClips(EditorState(playheadUs = 4_000_000)))
        val viewModel = viewModel()

        viewModel.addFrame(FrameArt.FILM)

        val frame = overlays().single()
        assertEquals(4_000_000, frame.startUs)
        assertEquals(10_000_000, frame.endUs, "to the project's end")
        assertEquals(LayerPlacement(), frame.placement, "over the whole picture")
        assertEquals("ff-frame:film-1080x1920", current().asset(frame.assetId)!!.uri, "the canvas's shape, 9:16")
        assertEquals(frame.id, viewModel.uiState.value.selectedClipId)
    }

    @Test
    fun aFrameTakesTheCanvasShape() = runTest {
        val wide = threeClips()
        repository.put(wide.copy(canvas = wide.canvas.copy(aspectRatio = AspectRatio.Landscape16x9)))
        val viewModel = viewModel()

        viewModel.addFrame(FrameArt.CORNERS)

        assertEquals("ff-frame:corners-1920x1080", current().asset(overlays().single().assetId)!!.uri)
    }

    @Test
    fun noRoomForAnotherOverlaySaysSo() = runTest {
        val full = (1..3).fold(threeClips()) { document, n ->
            document.addOverlay(photo(20 + n), atUs = 0, newId = "o$n", newTrackId = { "ov$n" }, nowMillis = 1)
        }
        assertEquals(3, full.timeline.tracks.count { it.kind == TrackKind.OVERLAY })
        repository.put(full)
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.addSticker(StickerArt.STAR)
            assertEquals(EditorEffect.ShowMessage(EditorMessage.NoRoom(TrackKind.OVERLAY)), awaitItem())
        }
        assertEquals(listOf("o1", "o2", "o3"), overlays().map { it.id })
        assertTrue(current().assets.none { OwnedMedia.isArt(it.uri) }, "nothing added")
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun artThatCannotBeMadeSaysSo() = runTest {
        repository.put(threeClips())
        directories.art.parentFile!!.mkdirs()
        directories.art.writeText("a file where the folder should be")
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.addSticker(StickerArt.CROWN)
            assertEquals(EditorEffect.ShowMessage(EditorMessage.ArtFailed), awaitItem())
            viewModel.addShape(ShapeKind.CIRCLE)
            assertEquals(EditorEffect.ShowMessage(EditorMessage.ArtFailed), awaitItem())
            viewModel.addFrame(FrameArt.DOTS)
            assertEquals(EditorEffect.ShowMessage(EditorMessage.ArtFailed), awaitItem())
        }
        assertTrue(overlays().isEmpty())
        assertTrue(current().assets.none { OwnedMedia.isArt(it.uri) })
        assertFalse(viewModel.uiState.value.canUndo, "nothing changed")
    }

    @Test
    fun addingArtIsOneUndoStep() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()

        viewModel.addShape(ShapeKind.HEART)
        assertEquals(1, overlays().size)
        assertTrue(viewModel.uiState.value.canUndo)

        viewModel.undo()

        assertTrue(overlays().isEmpty())
        assertEquals(listOf("a1", "a2", "a3"), current().assets.map { it.id }, "its picture goes with it")
        assertFalse(viewModel.uiState.value.canUndo, "one step")
        viewModel.redo()
        assertEquals(1, overlays().size)
    }

    @Test
    fun aMissingArtFileIsMadeAgain() = runTest {
        val uri = OwnedMedia.stickerUri("heart")
        val sticker = MediaAsset(id = "art-sticker-heart", uri = uri, kind = MediaKind.IMAGE, displayName = "Heart", width = 1024, height = 1024)
        repository.put(threeClips().addOverlay(sticker, atUs = 0, newId = "o1", newTrackId = { "ov1" }, nowMillis = 1))
        // As the phone answers for a file that is not there (the app's files were cleared).
        access.unreadable += locator.uriOf(uri, "p1")
        val file = ArtFiles.file(directories.art, uri)
        assertFalse(file.exists())

        val viewModel = viewModel()

        assertTrue(file.length() > 0, "drawn again")
        assertTrue("art-sticker-heart" !in viewModel.uiState.value.offlineAssetIds, "it reads as there")
    }

    private fun current(): ProjectDocument = repository.activeSession("p1")!!.document.value

    private fun overlays(): List<Clip> = current().timeline.tracks.filter { it.kind == TrackKind.OVERLAY }.flatMap { it.clips }

    private fun photo(n: Int) = MediaAsset("i$n", "content://media/external/images/media/$n", MediaKind.IMAGE, "IMG_$n.jpg", width = 1600, height = 900)
}
