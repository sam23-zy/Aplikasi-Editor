package com.frameflow.studio.feature.editor.captions

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.frameflow.studio.core.data.fonts.FontImport
import com.frameflow.studio.core.data.fonts.UserFont
import com.frameflow.studio.core.model.CaptionPosition
import com.frameflow.studio.core.model.Cue
import com.frameflow.studio.core.model.EditorState
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.Srt
import com.frameflow.studio.core.model.TextClip
import com.frameflow.studio.core.model.TextStyle
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.importCaptions
import com.frameflow.studio.core.model.withEditorState
import com.frameflow.studio.feature.editor.EditorEffect
import com.frameflow.studio.feature.editor.EditorMessage
import com.frameflow.studio.feature.editor.EditorTestRig
import com.frameflow.studio.feature.editor.EditorTool
import com.frameflow.studio.feature.editor.EditorViewModel
import kotlin.test.assertContentEquals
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
class EditorCaptionsTest : EditorTestRig() {
    private var cue = 0

    /** Three clips (10 s) with captions q1 "One" from 1 s to 3 s and q2 "Two" from 5 s to 7 s. */
    private fun withCaptions(
        editorState: EditorState = EditorState(),
        cues: List<Cue> = listOf(Cue(1_000_000, 3_000_000, "One"), Cue(5_000_000, 7_000_000, "Two")),
    ): ProjectDocument =
        threeClips()
            .importCaptions(cues, replace = true, newId = { "q${++cue}" }, newTrackId = { "captions" }, nowMillis = 1)
            .withEditorState(editorState)

    private fun EditorViewModel.cues(): List<TextClip> =
        uiState.value.lanes.filter { it.kind == TrackKind.CAPTIONS }.flatMap { it.items }.mapNotNull { it.text }.sortedBy { it.startUs }

    private fun EditorViewModel.words(): List<String> = cues().map { it.text }

    private fun srt(vararg cues: Cue): ByteArray = Srt.write(cues.toList()).toByteArray()

    @Test
    fun importAsksReplaceOrAddWhenCaptionsExist() = runTest {
        repository.put(withCaptions())
        val viewModel = viewModel()
        val file = srt(Cue(8_000_000, 9_000_000, "Three"))

        viewModel.importSrt(file, replace = null)
        val asking = assertNotNull(viewModel.uiState.value.captionImport)
        assertEquals(1, asking.incoming)
        assertEquals(2, asking.existing)
        assertEquals(listOf("One", "Two"), viewModel.words(), "nothing changes before the answer")

        viewModel.answerCaptionImport(replace = false)
        assertNull(viewModel.uiState.value.captionImport)
        assertEquals(listOf("One", "Two", "Three"), viewModel.words())

        viewModel.importSrt(file, replace = null)
        viewModel.answerCaptionImport(replace = true)
        assertEquals(listOf("Three"), viewModel.words())

        viewModel.importSrt(srt(Cue(1_000_000, 2_000_000, "Never")), replace = null)
        viewModel.answerCaptionImport(replace = null)
        assertNull(viewModel.uiState.value.captionImport)
        assertEquals(listOf("Three"), viewModel.words(), "cancelling imports nothing")
    }

    @Test
    fun importWithoutCaptionsDoesNotAsk() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.importSrt(srt(Cue(1_000_000, 2_000_000, "Hello")), replace = null)
            assertEquals(EditorEffect.ShowMessage(EditorMessage.CaptionsImported(imported = 1, skipped = 0)), awaitItem())
        }
        assertNull(viewModel.uiState.value.captionImport)
        assertEquals(listOf("Hello"), viewModel.words())
        viewModel.undo()
        assertTrue(viewModel.cues().isEmpty(), "an import is one step")
    }

    @Test
    fun importReportsSkippedCues() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        // The second cue has no words and the third ends before it starts.
        val file = (
            "1\r\n00:00:01,000 --> 00:00:02,000\r\nHello\r\n\r\n" +
                "2\r\n00:00:03,000 --> 00:00:04,000\r\n\r\n" +
                "3\r\n00:00:06,000 --> 00:00:05,000\r\nBackwards\r\n\r\n"
            ).toByteArray()

        viewModel.effects.test {
            viewModel.importSrt(file, replace = null)
            assertEquals(EditorEffect.ShowMessage(EditorMessage.CaptionsImported(imported = 1, skipped = 2)), awaitItem())
        }
        assertEquals(listOf("Hello"), viewModel.words())
    }

    @Test
    fun aFileWithoutCaptionsSaysSo() = runTest {
        repository.put(withCaptions())
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.importSrt("Not subtitles at all".toByteArray(), replace = null)
            assertEquals(EditorEffect.ShowMessage(EditorMessage.SrtUnreadable), awaitItem())
            documents.unavailable += "content://files/gone.srt"
            viewModel.importSrtFrom("content://files/gone.srt")
            assertEquals(EditorEffect.ShowMessage(EditorMessage.SrtUnreadable), awaitItem())
        }
        assertNull(viewModel.uiState.value.captionImport)
        assertEquals(listOf("One", "Two"), viewModel.words())
    }

    @Test
    fun importRefusesLargeFiles() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        val big = srt(Cue(1_000_000, 2_000_000, "Hello")) + ByteArray(Srt.MAX_BYTES) { ' '.code.toByte() }
        documents.files["content://files/big.srt"] = big

        viewModel.effects.test {
            viewModel.importSrtFrom("content://files/big.srt")
            assertEquals(EditorEffect.ShowMessage(EditorMessage.SrtTooLarge), awaitItem())
            viewModel.importSrt(big, replace = null)
            assertEquals(EditorEffect.ShowMessage(EditorMessage.SrtTooLarge), awaitItem())
        }
        assertTrue(viewModel.cues().isEmpty())
    }

    @Test
    fun aPickedFileIsReadAndImported() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        documents.files["content://files/talk.srt"] = srt(Cue(1_000_000, 2_000_000, "Hello"), Cue(3_000_000, 4_000_000, "There"))

        viewModel.importSrtFrom("content://files/talk.srt")

        assertEquals(listOf("Hello", "There"), viewModel.words())
    }

    @Test
    fun exportWritesTheCuesCutAtTheEnd() = runTest {
        // The project is 10 s: "Deux" is cut at the end and "Past" is left out.
        repository.put(
            withCaptions(
                cues = listOf(Cue(1_000_000, 3_000_000, "Café — one"), Cue(9_000_000, 12_000_000, "Deux"), Cue(12_500_000, 13_000_000, "Past")),
            ),
        )
        val viewModel = viewModel()
        val expected = Srt.write(listOf(Cue(1_000_000, 3_000_000, "Café — one"), Cue(9_000_000, 10_000_000, "Deux")))

        assertEquals(expected, viewModel.exportSrt())
        viewModel.effects.test {
            viewModel.exportSrtTo("content://files/trip.srt")
            assertEquals(EditorEffect.ShowMessage(EditorMessage.CaptionsExported), awaitItem())
        }
        assertContentEquals(expected.toByteArray(Charsets.UTF_8), documents.files["content://files/trip.srt"])
    }

    @Test
    fun anExportThatCannotBeWrittenSaysSo() = runTest {
        repository.put(withCaptions())
        val viewModel = viewModel()
        documents.unavailable += "content://files/locked.srt"

        viewModel.effects.test {
            viewModel.exportSrtTo("content://files/locked.srt")
            assertEquals(EditorEffect.ShowMessage(EditorMessage.CaptionsExportFailed), awaitItem())
        }
    }

    @Test
    fun addIsUnavailableInsideACue() = runTest {
        repository.put(withCaptions(EditorState(playheadUs = 2_000_000)))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.CAPTIONS)

        assertFalse(assertNotNull(viewModel.uiState.value.captions).canAdd)
        viewModel.addCaption()
        assertEquals(2, viewModel.cues().size)

        viewModel.seekTo(3_500_000)
        assertTrue(assertNotNull(viewModel.uiState.value.captions).canAdd)
        viewModel.addCaption()
        val added = viewModel.cues()[1]
        assertEquals(3_500_000L, added.startUs)
        assertEquals(1_500_000L, added.durationUs, "shortened to end where the next cue starts")
        assertEquals("Caption", added.text)
        assertEquals(added.id, viewModel.uiState.value.selectedClipId)
        assertEquals(added.id, viewModel.uiState.value.captions?.selectedId)
        assertEquals(EditorTool.CAPTIONS, viewModel.uiState.value.tool, "the panel stays open")
    }

    @Test
    fun editingACueIsOneStepOnDone() = runTest {
        repository.put(withCaptions())
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.CAPTIONS)

        viewModel.setCaptionText("q1", "One, edited")
        assertEquals(listOf("One, edited", "Two"), viewModel.words())
        viewModel.setCaptionText("q1", "One, edited")

        viewModel.undo()
        assertEquals(listOf("One", "Two"), viewModel.words())
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun positionChangeResetsTheOffset() = runTest {
        repository.put(withCaptions())
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.CAPTIONS)
        fun style() = assertNotNull(viewModel.uiState.value.captions).style

        viewModel.setCaptionStyle(style().copy(offset = 0.2f))
        assertEquals(0.2f, style().offset)

        viewModel.setCaptionStyle(style().copy(position = CaptionPosition.MIDDLE))
        assertEquals(CaptionPosition.MIDDLE, style().position)
        assertEquals(0f, style().offset)

        viewModel.setCaptionStyle(style().copy(position = CaptionPosition.TOP, offset = -0.25f))
        assertEquals(CaptionPosition.TOP, style().position)
        assertEquals(0.08f, style().offset)
    }

    @Test
    fun captionsOpenAtTheSelectedCue() = runTest {
        repository.put(withCaptions(EditorState(playheadUs = 0, selectedClipId = "q2")))
        val viewModel = viewModel()

        viewModel.openTool(EditorTool.CAPTIONS)

        val captions = assertNotNull(viewModel.uiState.value.captions)
        assertEquals("q2", captions.selectedId)
        assertEquals(5_000_000L, viewModel.uiState.value.playheadUs)
        assertEquals(listOf("One", "Two"), captions.cues.map { it.text })
    }

    @Test
    fun selectingACueGoesToIt() = runTest {
        repository.put(withCaptions(EditorState(playheadUs = 8_000_000)))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.CAPTIONS)

        viewModel.selectCaption("q1")

        assertEquals(1_000_000L, viewModel.uiState.value.playheadUs)
        assertEquals("q1", viewModel.uiState.value.captions?.selectedId)
        assertEquals(1_000_000L, player.seeks.last())
    }

    @Test
    fun setStartAndEndUseThePlayhead() = runTest {
        repository.put(withCaptions(EditorState(playheadUs = 500_000, selectedClipId = "q1")))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.CAPTIONS)
        viewModel.seekTo(500_000)

        viewModel.setCaptionStart("q1")
        viewModel.seekTo(4_000_000)
        viewModel.setCaptionEnd("q1")

        val one = viewModel.cues().first()
        assertEquals(500_000L, one.startUs)
        assertEquals(4_000_000L, one.endUs)
        viewModel.undo()
        assertEquals(3_000_000L, viewModel.cues().first().endUs, "each is a step")
    }

    @Test
    fun shiftMovesEveryCueButNeverBeforeZero() = runTest {
        repository.put(withCaptions())
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.CAPTIONS)

        viewModel.shiftCaptions(100_000)
        assertEquals(listOf(1_100_000L, 5_100_000L), viewModel.cues().map { it.startUs })

        repeat(20) { viewModel.shiftCaptions(-100_000) }
        assertEquals(listOf(0L, 4_000_000L), viewModel.cues().map { it.startUs })
    }

    @Test
    fun eachShiftIsAStep() = runTest {
        repository.put(withCaptions())
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.CAPTIONS)

        viewModel.shiftCaptions(100_000)
        viewModel.shiftCaptions(100_000)
        viewModel.undo()

        assertEquals(listOf(1_100_000L, 5_100_000L), viewModel.cues().map { it.startUs })
    }

    @Test
    fun deletingACueRemovesIt() = runTest {
        repository.put(withCaptions(EditorState(selectedClipId = "q1")))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.CAPTIONS)

        viewModel.deleteCaption("q1")

        assertEquals(listOf("Two"), viewModel.words())
        assertNull(viewModel.uiState.value.captions?.selectedId)
        assertEquals(EditorTool.CAPTIONS, viewModel.uiState.value.tool)
    }

    @Test
    fun anImportedFontStylesTheCaptions() = runTest {
        repository.put(withCaptions())
        fonts.nextImport = FontImport.Imported(UserFont("f1", "Brush", 1))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.CAPTIONS)

        viewModel.importFont("content://files/brush.ttf", "Brush.ttf")

        val captions = assertNotNull(viewModel.uiState.value.captions)
        assertEquals(TextStyle.font("f1"), captions.style.style.fontId)
        assertFalse(captions.missingFont)
    }

    @Test
    fun theCaptionsPanelIsOnlyForVideoProjects() = runTest {
        repository.put(document(type = ProjectType.PHOTO))
        val viewModel = viewModel()

        viewModel.openTool(EditorTool.CAPTIONS)

        assertNull(viewModel.uiState.value.tool)
        assertNull(viewModel.uiState.value.captions)
    }
}
