package com.frameflow.studio.feature.editor.text

import androidx.media3.transformer.Composition
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.frameflow.studio.core.data.fonts.FontImport
import com.frameflow.studio.core.data.fonts.UserFont
import com.frameflow.studio.core.model.EditorState
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.TextClip
import com.frameflow.studio.core.model.TextStyle
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.addText
import com.frameflow.studio.core.model.maxTracks
import com.frameflow.studio.core.model.withEditorState
import com.frameflow.studio.feature.editor.EditorEffect
import com.frameflow.studio.feature.editor.EditorMessage
import com.frameflow.studio.feature.editor.EditorTestRig
import com.frameflow.studio.feature.editor.EditorTool
import com.frameflow.studio.feature.editor.EditorViewModel
import com.frameflow.studio.feature.editor.Selection
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditorTextTest : EditorTestRig() {
    private var track = 0

    /** Three clips (10 s) with a title "Hello" from 1 s to 4 s. */
    private fun withTitle(editorState: EditorState = EditorState(), style: TextStyle = TextStyle()): ProjectDocument =
        threeClips()
            .addText(TextClip("t1", 1_000_000, 3_000_000, "Hello", style = style), { "x${++track}" }, nowMillis = 1)
            .withEditorState(editorState)

    private fun EditorViewModel.title(id: String): TextClip? =
        uiState.value.lanes.filter { it.kind == TrackKind.TEXT }.flatMap { it.items }.firstOrNull { it.id == id }?.text

    /** Whether the last composition the preview got draws texts over the picture. */
    private fun Composition.drawsTexts(): Boolean = effects.videoEffects.any { it.javaClass.simpleName == "OverlayEffect" }

    @Test
    fun addTextGoesAtThePlayheadAndOpensTheEditTab() = runTest {
        repository.put(threeClips(EditorState(playheadUs = 4_000_000)))
        val viewModel = viewModel()

        viewModel.addText()

        val state = viewModel.uiState.value
        val added = assertNotNull(state.selectedClipId)
        val text = assertNotNull(viewModel.title(added))
        assertEquals(4_000_000L, text.startUs)
        assertEquals(TextClip.DEFAULT_US, text.durationUs)
        assertEquals("Text", text.text)
        assertTrue(state.selection is Selection.Text)
        assertEquals(EditorTool.TEXT, state.tool)
        val panel = assertNotNull(state.textPanel)
        assertEquals(TextTab.EDIT, panel.tab)
        assertEquals(added, panel.text.id)
    }

    @Test
    fun addTextSaysWhenEveryTextLaneIsTakenThere() = runTest {
        var document = threeClips()
        repeat(TrackKind.TEXT.maxTracks) { n ->
            document = document.addText(TextClip("t$n", 0, 5_000_000, "Busy $n"), { "x$n" }, nowMillis = 1)
        }
        repository.put(document.withEditorState(EditorState(playheadUs = 2_000_000)))
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.addText()
            assertEquals(EditorEffect.ShowMessage(EditorMessage.NoRoom(TrackKind.TEXT)), awaitItem())
        }
        assertNull(viewModel.uiState.value.tool)
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun typingIsOneUndoStepPerPause() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        viewModel.addText()
        val id = viewModel.uiState.value.selectedClipId!!

        viewModel.typeText(id, "Hi")
        repository.now += 400
        viewModel.typeText(id, "Hi there")
        repository.now += 1_500
        viewModel.typeText(id, "Hi there!")
        assertEquals("Hi there!", viewModel.title(id)?.text)

        viewModel.undo()
        assertEquals("Hi there", viewModel.title(id)?.text)
        viewModel.undo()
        assertEquals("Text", viewModel.title(id)?.text)
        viewModel.undo()
        assertNull(viewModel.title(id), "the add is a step of its own")
    }

    @Test
    fun changingTabsEndsATypingStep() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        viewModel.addText()
        val id = viewModel.uiState.value.selectedClipId!!

        viewModel.typeText(id, "One")
        viewModel.setTextTab(TextTab.STYLE)
        viewModel.setTextTab(TextTab.EDIT)
        viewModel.typeText(id, "One two")

        viewModel.undo()
        assertEquals("One", viewModel.title(id)?.text)
    }

    @Test
    fun eachStyleChoiceIsOneStep() = runTest {
        repository.put(withTitle(EditorState(selectedClipId = "t1")))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.TEXT)
        val title = viewModel.title("t1")!!

        viewModel.updateText(title.copy(style = title.style.copy(bold = false)))
        viewModel.updateText(title.copy(style = title.style.copy(bold = false, colorArgb = 0xFFFF0000.toInt())))

        viewModel.undo()
        assertEquals(0xFFFFFFFF.toInt(), viewModel.title("t1")?.style?.colorArgb)
        assertFalse(viewModel.title("t1")!!.style.bold)
    }

    @Test
    fun openPanelLeavesTheTextOutOfThePreview() = runTest {
        repository.put(withTitle(EditorState(selectedClipId = "t1")))
        val viewModel = viewModel()
        assertTrue(player.compositions.last()!!.drawsTexts())
        assertTrue(viewModel.uiState.value.stillTexts.none { it.shown }, "the preview draws it")

        viewModel.openTool(EditorTool.TEXT)
        assertFalse(player.compositions.last()!!.drawsTexts())
        val still = viewModel.uiState.value.stillTexts.single()
        assertEquals("t1", still.text.id)
        assertTrue(still.shown)

        // Edits to the text drawn on the stage rebuild nothing.
        val built = player.compositions.size
        viewModel.typeText("t1", "Hello there")
        assertEquals(built, player.compositions.size)
        assertEquals("Hello there", viewModel.uiState.value.stillTexts.single().text.text)

        viewModel.openTool(null)
        assertTrue(player.compositions.last()!!.drawsTexts())
        assertTrue(viewModel.uiState.value.stillTexts.none { it.shown }, "back in the preview, which is ready")
    }

    @Test
    fun theAnimationTabLetsThePreviewDrawTheTextAsItMoves() = runTest {
        repository.put(withTitle(EditorState(selectedClipId = "t1")))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.TEXT)
        assertFalse(player.compositions.last()!!.drawsTexts())

        viewModel.setTextTab(TextTab.ANIMATION)
        assertTrue(player.compositions.last()!!.drawsTexts(), "the preview plays its way in and out")
        assertTrue(viewModel.uiState.value.stillTexts.none { it.shown })

        viewModel.setTextTab(TextTab.STYLE)
        assertFalse(player.compositions.last()!!.drawsTexts())
        assertTrue(viewModel.uiState.value.stillTexts.single().shown)
    }

    @Test
    fun closingOnBlankTextRemovesIt() = runTest {
        repository.put(withTitle())
        val viewModel = viewModel()
        viewModel.addText()
        val id = viewModel.uiState.value.selectedClipId!!
        viewModel.typeText(id, "  ")

        viewModel.openTool(null)

        assertNull(viewModel.title(id))
        assertFalse(viewModel.uiState.value.canUndo, "the add and the removal leave no step behind")

        viewModel.selectClip("t1")
        viewModel.openTool(EditorTool.TEXT)
        viewModel.typeText("t1", "")
        viewModel.openTool(null)
        assertNull(viewModel.title("t1"))
        viewModel.undo()
        assertEquals("Hello", viewModel.title("t1")?.text, "an older text comes back")
    }

    @Test
    fun stageGestureIsOneUndoStep() = runTest {
        repository.put(withTitle(EditorState(selectedClipId = "t1")))
        val viewModel = viewModel()

        viewModel.moveItemStart("t1")
        assertFalse(player.compositions.last()!!.drawsTexts(), "the stage draws it while it moves")
        assertTrue(viewModel.uiState.value.stillTexts.single().shown)
        val moved = LayerPlacement(centerX = 0.3f, centerY = 0.7f, scale = 1.5f, rotationDegrees = 20f)
        viewModel.setPlacement("t1", moved)

        assertEquals(moved, viewModel.title("t1")?.placement)
        assertTrue(player.compositions.last()!!.drawsTexts())
        viewModel.undo()
        assertEquals(LayerPlacement(), viewModel.title("t1")?.placement)
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun fontTabNamesAMissingFont() = runTest {
        repository.put(withTitle(EditorState(selectedClipId = "t1"), style = TextStyle(fontId = TextStyle.font("gone"))))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.TEXT)
        viewModel.setTextTab(TextTab.FONT)

        val panel = viewModel.uiState.value.textPanel!!
        assertEquals(TextTab.FONT, panel.tab)
        assertTrue(panel.missingFont)

        viewModel.updateText(panel.text.copy(style = panel.text.style.copy(fontId = "system:serif")))
        assertFalse(viewModel.uiState.value.textPanel!!.missingFont)
    }

    @Test
    fun aBuiltinFontIsKnownAndNamedInItsFace() = runTest {
        repository.put(withTitle(EditorState(selectedClipId = "t1"), style = TextStyle(fontId = TextStyle.builtin("anton"))))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.TEXT)
        viewModel.setTextTab(TextTab.FONT)

        val panel = viewModel.uiState.value.textPanel!!
        assertFalse(panel.missingFont)
        assertTrue(TextStyle.builtin("anton") in panel.faces, "the bundled fonts' faces are read for the picker")

        viewModel.updateText(panel.text.copy(style = panel.text.style.copy(fontId = TextStyle.builtin("gone"))))
        assertTrue(viewModel.uiState.value.textPanel!!.missingFont, "a bundled font this version lacks is named missing")
    }

    @Test
    fun importedFontIsOffered() = runTest {
        repository.put(withTitle(EditorState(selectedClipId = "t1")))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.TEXT)
        viewModel.setTextTab(TextTab.FONT)
        fonts.nextImport = FontImport.Imported(UserFont("f1", "Brush", addedAtMillis = 5))

        viewModel.importFont("content://files/brush.ttf", "Brush.ttf")

        val panel = viewModel.uiState.value.textPanel!!
        assertEquals(listOf(UserFont("f1", "Brush", 5)), panel.fonts)
        assertEquals(TextStyle.font("f1"), panel.text.style.fontId, "the new font is put on the text")
        assertFalse(panel.missingFont)
    }

    @Test
    fun aFontThatIsRefusedSaysWhy() = runTest {
        repository.put(withTitle(EditorState(selectedClipId = "t1")))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.TEXT)
        fonts.nextImport = FontImport.NotAFont

        viewModel.effects.test {
            viewModel.importFont("content://files/notes.txt", "notes.txt")
            assertEquals(EditorEffect.ShowMessage(EditorMessage.FontRefused(FontImport.NotAFont)), awaitItem())
        }
        assertEquals(TextStyle.SANS, viewModel.title("t1")?.style?.fontId)
    }

    @Test
    fun deletingAFontInUseShowsItsTextsInSans() = runTest {
        fonts.nextImport = FontImport.Imported(UserFont("f1", "Brush", addedAtMillis = 5))
        repository.put(withTitle(EditorState(selectedClipId = "t1")))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.TEXT)
        viewModel.importFont("content://files/brush.ttf", "Brush.ttf")

        viewModel.deleteFont("f1")

        val panel = viewModel.uiState.value.textPanel!!
        assertTrue(panel.fonts.isEmpty())
        assertTrue(panel.missingFont)
    }
}
