package com.frameflow.studio.feature.editor.photo

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.frameflow.studio.core.model.ImageLayer
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.PhotoEdit
import com.frameflow.studio.core.model.PhotoText
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.TextStyle
import com.frameflow.studio.feature.editor.EditorEffect
import com.frameflow.studio.feature.editor.EditorMessage
import com.frameflow.studio.feature.editor.EditorTestRig
import com.frameflow.studio.feature.editor.EditorTool
import com.frameflow.studio.feature.editor.EditorViewModel
import com.frameflow.studio.feature.editor.R
import com.frameflow.studio.feature.editor.text.TextTab
import android.content.Context
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/** Words on a photo in the editor's view model: adding, typing, picking, the limit and their fonts. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhotoTextTest : EditorTestRig() {
    private val picture = MediaAsset(
        id = "a1",
        uri = "content://media/external/images/media/1",
        kind = MediaKind.IMAGE,
        displayName = "IMG_1.jpg",
        width = 4000,
        height = 3000,
    )

    private val logo = MediaAsset(
        id = "a2",
        uri = "content://media/external/images/media/2",
        kind = MediaKind.IMAGE,
        displayName = "LOGO.png",
        width = 400,
        height = 400,
    )

    private fun photoProject(texts: List<PhotoText> = emptyList(), layers: List<ImageLayer> = emptyList()): ProjectDocument =
        document(ProjectType.PHOTO).copy(assets = listOf(picture, logo), photo = PhotoEdit(layers = layers, texts = texts))

    private fun saved(): ProjectDocument = repository.activeSession("p1")!!.document.value

    private fun EditorViewModel.editor() = uiState.value.photoEditor!!

    @Test
    fun addTextPutsItAtTheCentreAndOpensThePanel() = runTest {
        repository.put(photoProject())
        val viewModel = viewModel()

        viewModel.addPhotoText()

        val text = saved().photo.texts.single()
        assertEquals("Text", text.text, "the localised word")
        assertEquals(LayerPlacement(), text.placement, "at the centre, at its own size")
        assertEquals(TextStyle(), text.style, "in the default title style")
        val state = viewModel.uiState.value
        assertEquals(EditorTool.TEXT, state.tool)
        assertEquals(text.id, state.textPanel?.text?.id)
        assertEquals("Text", state.textPanel?.text?.text)
        assertEquals(TextTab.EDIT, state.textPanel?.tab)
        assertEquals(text.id, viewModel.editor().selectedTextId, "it is picked")
        assertNull(viewModel.editor().selectedLayerId)

        viewModel.undo()
        assertEquals(emptyList(), saved().photo.texts, "adding is one step")
        assertNull(viewModel.uiState.value.tool, "its panel goes with it")
    }

    @Test
    fun typingIsOneUndoStepPerPause() = runTest {
        repository.put(photoProject())
        val viewModel = viewModel()
        viewModel.addPhotoText()
        val id = saved().photo.texts.single().id

        viewModel.typePhotoText(id, "Hi")
        repository.now += 400
        viewModel.typePhotoText(id, "Hi there")
        repository.now += 1_500
        viewModel.typePhotoText(id, "Hi there!")
        assertEquals("Hi there!", saved().photo.texts.single().text)
        assertEquals("Hi there!", viewModel.uiState.value.textPanel?.text?.text)

        viewModel.undo()
        assertEquals("Hi there", saved().photo.texts.single().text, "the typing after the pause is one step")
        viewModel.undo()
        assertEquals("Text", saved().photo.texts.single().text, "the typing before it is another")
        viewModel.undo()
        assertEquals(emptyList(), saved().photo.texts, "the add is a step of its own")
    }

    @Test
    fun aStyleOrPlaceKeepsTheWordsAndIsItsOwnStep() = runTest {
        repository.put(photoProject(listOf(PhotoText("t1", "Hello"))))
        val viewModel = viewModel()
        viewModel.selectPhotoText("t1")
        viewModel.openTool(EditorTool.TEXT)

        viewModel.typePhotoText("t1", "Hello there")
        viewModel.updatePhotoText(PhotoText("t1", "Hello", TextStyle(bold = false), LayerPlacement(centerX = 0.3f)))

        val text = saved().photo.texts.single()
        assertEquals("Hello there", text.text, "the words stay as typed")
        assertFalse(text.style.bold)
        assertEquals(0.3f, text.placement.centerX)
        viewModel.undo()
        assertEquals(PhotoText("t1", "Hello there"), saved().photo.texts.single())
    }

    @Test
    fun twentyFirstTextSaysTheLimit() = runTest {
        val twenty = (1..PhotoText.MAX_TEXTS).map { PhotoText("t$it", "Word $it") }
        repository.put(photoProject(twenty))
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.addPhotoText()
            assertEquals(EditorEffect.ShowMessage(EditorMessage.PhotoTextsFull), awaitItem())
        }

        assertEquals(twenty, saved().photo.texts, "no twenty-first")
        assertNull(viewModel.uiState.value.tool)
        val resources = ApplicationProvider.getApplicationContext<Context>().resources
        assertEquals("Up to 20 texts on a photo", resources.getQuantityString(R.plurals.photo_message_texts_full, 20, 20))
    }

    @Test
    fun blankWordsGoAsThePanelCloses() = runTest {
        repository.put(photoProject(listOf(PhotoText("t1", "Hello"))))
        val viewModel = viewModel()
        viewModel.addPhotoText()
        val added = saved().photo.texts.last().id
        viewModel.typePhotoText(added, "  ")
        assertEquals("Text", saved().photo.texts.last().text, "a photo never keeps blank words")

        viewModel.openTool(null)

        assertEquals(listOf("t1"), saved().photo.texts.map { it.id })
        assertFalse(viewModel.uiState.value.canUndo, "the add and the removal leave no step behind")

        viewModel.selectPhotoText("t1")
        viewModel.openTool(EditorTool.TEXT)
        viewModel.typePhotoText("t1", "")
        viewModel.openTool(null)
        assertEquals(emptyList(), saved().photo.texts)
        assertNull(viewModel.editor().selectedTextId, "nothing is left picked")
        viewModel.undo()
        assertEquals("Hello", saved().photo.texts.single().text, "an older text comes back")

        viewModel.selectPhotoText("t1")
        viewModel.openTool(EditorTool.TEXT)
        viewModel.typePhotoText("t1", "")
        viewModel.typePhotoText("t1", "Hey")
        viewModel.openTool(null)
        assertEquals("Hey", saved().photo.texts.single().text, "words typed again are kept")
    }

    @Test
    fun theTextPanelFollowsThePickedText() = runTest {
        repository.put(photoProject(listOf(PhotoText("t1", "One"), PhotoText("t2", "Two")), listOf(ImageLayer(id = "l1", assetId = "a2"))))
        val viewModel = viewModel()

        viewModel.openTool(EditorTool.TEXT)
        assertNull(viewModel.uiState.value.tool, "Text opens on a picked text only")

        viewModel.selectPhotoText("t1")
        viewModel.openTool(EditorTool.TEXT)
        assertEquals("t1", viewModel.uiState.value.textPanel?.text?.id)

        viewModel.selectPhotoText("t2")
        assertEquals(EditorTool.TEXT, viewModel.uiState.value.tool)
        assertEquals("t2", viewModel.uiState.value.textPanel?.text?.id, "the panel moves to the text picked")

        viewModel.selectPhotoText(null)
        assertNull(viewModel.uiState.value.tool, "with none picked it closes")

        viewModel.selectLayer("l1")
        assertEquals("l1", viewModel.editor().selectedLayerId)
        viewModel.selectPhotoText("t2")
        assertEquals("t2", viewModel.editor().selectedTextId)
        assertNull(viewModel.editor().selectedLayerId, "one thing is picked at a time")
        viewModel.selectLayer("l1")
        assertNull(viewModel.editor().selectedTextId)
    }

    @Test
    fun movingAndRemovingTextsAreStepsInTheirOwnList() = runTest {
        repository.put(photoProject(listOf(PhotoText("t1", "One"), PhotoText("t2", "Two"))))
        val viewModel = viewModel()
        viewModel.selectPhotoText("t1")

        viewModel.movePhotoText("t1", 1)
        assertEquals(listOf("t2", "t1"), saved().photo.texts.map { it.id })
        viewModel.removePhotoText("t1")
        assertEquals(listOf("t2"), saved().photo.texts.map { it.id })
        assertNull(viewModel.editor().selectedTextId, "a text taken away is no longer picked")

        viewModel.undo()
        viewModel.undo()
        assertEquals(listOf("t1", "t2"), saved().photo.texts.map { it.id })
    }

    @Test
    fun aTextShowsOnceItsFontIsLoaded() = runTest {
        repository.put(photoProject(listOf(PhotoText("t1", "Hello", TextStyle(fontId = "serif")))))
        val gate = CompletableDeferred<Unit>()
        fonts.warmGate = gate
        val viewModel = viewModel()

        assertEquals(emptyList(), viewModel.editor().spec!!.texts, "never drawn in another font meanwhile")
        assertTrue(fonts.warmed.any { "serif" in it }, "its font is loaded: ${fonts.warmed}")

        gate.complete(Unit)

        assertEquals(listOf("t1"), viewModel.editor().spec!!.texts.map { it.id })
    }

    @Test
    fun eachTextHasItsSizeOnThePhoto() = runTest {
        repository.put(photoProject(listOf(PhotoText("t1", "Hello"), PhotoText("t2", "Hello", placement = LayerPlacement(scale = 2f)))))
        val viewModel = viewModel()

        val boxes = viewModel.editor().textBoxes
        val one = boxes.getValue("t1")
        val two = boxes.getValue("t2")
        assertTrue(one.width > 0f && one.height > 0f && one.width < 1f, "$one")
        assertEquals(1f, one.scale)
        assertEquals(2f, two.scale)
        assertEquals(one.width * 2f, two.width, one.width * 0.2f, "twice the scale, about twice as wide")
    }
}
