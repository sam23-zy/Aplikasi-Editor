package com.frameflow.studio.feature.editor.captions

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.frameflow.studio.core.ai.engine.AiFailure
import com.frameflow.studio.core.ai.engine.AiProgress
import com.frameflow.studio.core.ai.engine.HeardResult
import com.frameflow.studio.core.ai.engine.HeardWord
import com.frameflow.studio.core.ai.engine.SpeechLanguage
import com.frameflow.studio.core.ai.speech.CaptionCues
import com.frameflow.studio.core.model.Cue
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ai.EngineState
import com.frameflow.studio.core.model.captions
import com.frameflow.studio.core.model.importCaptions
import com.frameflow.studio.feature.editor.EditorEffect
import com.frameflow.studio.feature.editor.EditorMessage
import com.frameflow.studio.feature.editor.EditorTestRig
import com.frameflow.studio.feature.editor.EditorTool
import com.frameflow.studio.feature.editor.navigation.EditorRoute
import com.frameflow.studio.feature.editor.navigation.EditorStartTool
import com.frameflow.studio.feature.editor.text
import com.frameflow.studio.feature.editor.work.EditorWork
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class AutoCaptionsViewModelTest : EditorTestRig() {
    /** Two sentences, the second after a pause: two cues. */
    private val words = listOf(
        HeardWord("Hello", 500_000, 900_000),
        HeardWord("there.", 900_000, 1_400_000),
        HeardWord("Welcome", 3_000_000, 3_500_000),
        HeardWord("back", 3_500_000, 3_900_000),
    )

    private fun saved(): ProjectDocument = repository.activeSession("p1")!!.document.value

    private fun texts() = saved().captions.map { it.text }

    private val resources get() = ApplicationProvider.getApplicationContext<Context>().resources

    /** The three clips with one caption, "Old", from 6 s to 7 s. */
    private fun withOldCaption() =
        threeClips().importCaptions(listOf(Cue(6_000_000, 7_000_000, "Old")), replace = true, newId = { "k1" }, newTrackId = { "cap" }, nowMillis = 1)

    @Test
    fun heardWordsBecomeOneUndoableImport() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        speech.captionsResult = HeardResult.Heard(words, lengthUs = 10_000_000)
        viewModel.openTool(EditorTool.CAPTIONS)
        viewModel.openAutoCaptions()

        viewModel.effects.test {
            viewModel.startAutoCaptions()
            assertEquals(EditorEffect.ShowMessage(EditorMessage.CaptionsAdded(2)), awaitItem())
        }

        assertEquals(listOf("captions:en-US"), speech.requests)
        assertEquals(
            CaptionCues.group(words).map { Triple(it.startUs, it.endUs, it.text) },
            saved().captions.map { Triple(it.startUs, it.endUs, it.text) },
            "the cues follow the words",
        )
        assertNull(viewModel.uiState.value.autoCaptions, "the sheet closes as listening starts")
        assertNull(viewModel.uiState.value.work)
        assertEquals(EditorTool.CAPTIONS, viewModel.uiState.value.tool, "the new cues show in the panel")

        viewModel.undo()

        assertEquals(emptyList(), saved().captions, "one undo takes them all away")
        assertFalse(viewModel.uiState.value.canUndo)
        assertEquals("Added 2 captions", EditorMessage.CaptionsAdded(2).text(resources))
        assertEquals("Added 1 caption", EditorMessage.CaptionsAdded(1).text(resources))
    }

    @Test
    fun replaceIsOnWhenCaptionsExist() = runTest {
        repository.put(withOldCaption())
        val viewModel = viewModel()
        speech.captionsResult = HeardResult.Heard(words, lengthUs = 10_000_000)

        viewModel.openAutoCaptions()

        val sheet = assertNotNull(viewModel.uiState.value.autoCaptions)
        assertTrue(sheet.hasCaptions)
        assertTrue(sheet.replace, "on by default")
        viewModel.startAutoCaptions()
        assertEquals(listOf("Hello there.", "Welcome back"), texts())

        viewModel.undo()
        viewModel.openAutoCaptions()
        viewModel.setReplaceCaptions(false)
        assertFalse(viewModel.uiState.value.autoCaptions!!.replace)
        viewModel.startAutoCaptions()

        assertEquals(listOf("Hello there.", "Welcome back", "Old"), texts(), "added among the captions already there")
    }

    @Test
    fun aProjectWithoutCaptionsHasNothingToReplace() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()

        viewModel.openAutoCaptions()

        assertFalse(viewModel.uiState.value.autoCaptions!!.hasCaptions)
    }

    @Test
    fun noSpeechChangesNothing() = runTest {
        repository.put(withOldCaption())
        val viewModel = viewModel()
        speech.captionsResult = HeardResult.NoSpeech
        viewModel.openAutoCaptions()

        viewModel.effects.test {
            viewModel.startAutoCaptions()
            assertEquals(EditorEffect.ShowMessage(EditorMessage.NoSpeech), awaitItem())

            // Only blanks heard is no speech either.
            speech.captionsResult = HeardResult.Heard(listOf(HeardWord(" ", 0, 300_000)), lengthUs = 10_000_000)
            viewModel.openAutoCaptions()
            viewModel.startAutoCaptions()
            assertEquals(EditorEffect.ShowMessage(EditorMessage.NoSpeech), awaitItem())
        }

        assertEquals(listOf("Old"), texts(), "the captions there stay, even with Replace on")
        assertFalse(viewModel.uiState.value.canUndo)
        assertEquals("No speech found", EditorMessage.NoSpeech.text(resources))
    }

    @Test
    fun tooLongSaysTheLimit() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        speech.captionsResult = HeardResult.TooLong
        viewModel.openAutoCaptions()

        viewModel.effects.test {
            viewModel.startAutoCaptions()
            assertEquals(EditorEffect.ShowMessage(EditorMessage.SpeechTooLong), awaitItem())
        }

        assertFalse(viewModel.uiState.value.canUndo)
        assertEquals("Captions can listen to up to 60 minutes at a time", EditorMessage.SpeechTooLong.text(resources))
    }

    @Test
    fun aFailureSaysWhy() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        speech.captionsResult = HeardResult.Failed(AiFailure.DOWNLOAD_FAILED)
        viewModel.openAutoCaptions()

        viewModel.effects.test {
            viewModel.startAutoCaptions()
            assertEquals(EditorEffect.ShowMessage(EditorMessage.AiFailed(AiFailure.DOWNLOAD_FAILED)), awaitItem())
        }

        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun aCancelledRunChangesNothing() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        speech.captionsResult = HeardResult.Heard(words, lengthUs = 10_000_000)
        val gate = CompletableDeferred<Unit>().also { speech.gate = it }
        viewModel.openAutoCaptions()

        viewModel.startAutoCaptions()

        assertIs<EditorWork.Listening>(viewModel.uiState.value.work)
        viewModel.cancelWork()
        gate.complete(Unit)

        assertNull(viewModel.uiState.value.work)
        assertEquals(emptyList(), saved().captions)
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun listeningNamesThePart() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        speech.gate = CompletableDeferred()
        speech.gateProgress = AiProgress.Working(0.5f, part = 2, of = 4)
        viewModel.openAutoCaptions()

        viewModel.startAutoCaptions()

        // Item 2 of 4, half heard: 37.5% of the whole, in whole percent.
        assertEquals(EditorWork.Listening(0.37f, part = 2, of = 4, downloading = false), viewModel.uiState.value.work)
        assertEquals("Listening… 2 of 4", resources.getString(com.frameflow.studio.feature.editor.R.string.editor_listening, 2, 4))
    }

    @Test
    fun theSpeechModelDownloadShowsItsPercent() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        speech.gate = CompletableDeferred()
        speech.gateProgress = AiProgress.Downloading(0.4f)
        viewModel.openAutoCaptions()

        viewModel.startAutoCaptions()

        val work = assertIs<EditorWork.Listening>(viewModel.uiState.value.work)
        assertEquals(0.4f, work.progress)
        assertTrue(work.downloading)
    }

    @Test
    fun theAppLanguageIsChosenFirst() = runTest {
        repository.put(threeClips())
        locales.appLanguage = "ms"
        val viewModel = viewModel()

        viewModel.openAutoCaptions()

        assertEquals("ms-MY", viewModel.uiState.value.autoCaptions!!.selected, "downloaded as it starts")
        assertEquals(listOf("en-US", "ms-MY", "id-ID"), viewModel.uiState.value.autoCaptions!!.languages.map { it.tag })

        viewModel.chooseCaptionLanguage("id-ID")
        assertEquals("id-ID", viewModel.uiState.value.autoCaptions!!.selected)
        viewModel.startAutoCaptions()
        assertEquals(listOf("captions:id-ID"), speech.requests)

        viewModel.openAutoCaptions()
        assertEquals("id-ID", viewModel.uiState.value.autoCaptions!!.selected, "the language chosen is kept for next time")
    }

    @Test
    fun aLanguageNotOnThisPhoneCannotBeChosen() = runTest {
        repository.put(threeClips())
        speech.languages = listOf(SpeechLanguage("en-US", EngineState.READY), SpeechLanguage("id-ID", EngineState.UNAVAILABLE))
        locales.appLanguage = "in"
        val viewModel = viewModel()

        viewModel.openAutoCaptions()
        assertEquals("en-US", viewModel.uiState.value.autoCaptions!!.selected)
        viewModel.chooseCaptionLanguage("id-ID")

        assertEquals("en-US", viewModel.uiState.value.autoCaptions!!.selected)
    }

    @Test
    fun withNoLanguageThatCanRunNothingStarts() = runTest {
        repository.put(threeClips())
        speech.languages = speech.languages.map { it.copy(state = EngineState.UNAVAILABLE) }
        val viewModel = viewModel()

        viewModel.openAutoCaptions()
        assertNull(viewModel.uiState.value.autoCaptions!!.selected)
        viewModel.startAutoCaptions()

        assertEquals(emptyList(), speech.requests)
        assertNull(viewModel.uiState.value.work)
    }

    @Test
    fun downloadingShowsPercentThenReady() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        val gate = CompletableDeferred<Unit>().also { speech.gate = it }
        viewModel.openAutoCaptions()

        viewModel.downloadCaptionLanguage("ms-MY")

        assertEquals(mapOf("ms-MY" to 0.5f), viewModel.uiState.value.autoCaptions!!.downloading)
        assertNull(viewModel.uiState.value.work, "the editor does not wait for a download")
        gate.complete(Unit)

        val sheet = viewModel.uiState.value.autoCaptions!!
        assertEquals(emptyMap(), sheet.downloading)
        assertEquals(EngineState.READY, sheet.languages.single { it.tag == "ms-MY" }.state)
        assertEquals(listOf("download:ms-MY"), speech.requests)
    }

    @Test
    fun aFailedDownloadSaysSo() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        speech.downloadResult = EngineState.DOWNLOADABLE
        viewModel.openAutoCaptions()

        viewModel.effects.test {
            viewModel.downloadCaptionLanguage("ms-MY")
            assertEquals(EditorEffect.ShowMessage(EditorMessage.AiFailed(AiFailure.DOWNLOAD_FAILED)), awaitItem())
        }

        val sheet = viewModel.uiState.value.autoCaptions!!
        assertEquals(emptyMap(), sheet.downloading)
        assertEquals(EngineState.DOWNLOADABLE, sheet.languages.single { it.tag == "ms-MY" }.state, "it can be tried again")
        assertEquals("ms-MY", sheet.downloadFailed, "said in its row too: the sheet covers the message")

        speech.downloadResult = EngineState.READY
        viewModel.downloadCaptionLanguage("ms-MY")
        assertNull(viewModel.uiState.value.autoCaptions!!.downloadFailed, "trying again clears it")
    }

    @Test
    fun closingTheSheetStartsNothing() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        viewModel.openAutoCaptions()

        viewModel.closeAutoCaptions()

        assertNull(viewModel.uiState.value.autoCaptions)
        assertEquals(emptyList(), speech.requests)
    }

    @Test
    fun quickCaptionsOpensTheSheet() = runTest {
        repository.put(project(video(1, seconds = 8)))

        val viewModel = viewModel(route = EditorRoute("p1", startTool = EditorStartTool.CAPTIONS))

        assertEquals(EditorTool.CAPTIONS, viewModel.uiState.value.tool)
        assertEquals("en-US", viewModel.uiState.value.autoCaptions?.selected)
        assertEquals(emptyList(), speech.requests, "it waits for Start")
    }
}
