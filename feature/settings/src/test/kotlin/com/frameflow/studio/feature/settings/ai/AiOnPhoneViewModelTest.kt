package com.frameflow.studio.feature.settings.ai

import app.cash.turbine.test
import com.frameflow.studio.core.ai.engine.EngineStatus
import com.frameflow.studio.core.ai.engine.OfflineVoice
import com.frameflow.studio.core.ai.engine.UnavailableReason
import com.frameflow.studio.core.ai.engine.VoiceList
import com.frameflow.studio.core.model.ai.AiEngine
import com.frameflow.studio.core.model.ai.EngineState
import com.frameflow.studio.core.testing.FakeAiEngines
import com.frameflow.studio.core.testing.FakeEngineInstaller
import com.frameflow.studio.core.testing.FakeSpeechListener
import com.frameflow.studio.core.testing.FakeVoiceMaker
import com.frameflow.studio.core.testing.MainDispatcherRule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AiOnPhoneViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val engines = FakeAiEngines()
    private val installer = FakeEngineInstaller()
    private val speech = FakeSpeechListener()
    private val voices = FakeVoiceMaker()

    private fun viewModel() = AiOnPhoneViewModel(engines, installer, speech, voices)

    @Test
    fun rowsShowEachEngine() = runTest {
        engines.states[AiEngine.FACES] = EngineStatus(EngineState.DOWNLOADABLE)

        val state = viewModel().state.value

        assertTrue(state.loaded)
        assertEquals(EngineRow(AiEngine.SUBJECTS, EngineState.READY), state.subjects)
        assertEquals(EngineRow(AiEngine.FACES, EngineState.DOWNLOADABLE), state.faces)
        assertEquals(
            listOf(LanguageRow("en-US", EngineState.READY), LanguageRow("ms-MY", EngineState.DOWNLOADABLE), LanguageRow("id-ID", EngineState.DOWNLOADABLE)),
            state.speech,
        )
        assertNull(state.speechUnavailable)
        assertEquals(VoicesRow(engineName = "Fake speech", count = 2, state = EngineState.READY), state.voices)
        assertEquals(1, voices.releases, "the voices are counted, then let go")
    }

    @Test
    fun downloadShowsProgressThenReady() = runTest {
        engines.states[AiEngine.SUBJECTS] = EngineStatus(EngineState.DOWNLOADABLE)
        val gate = CompletableDeferred<Unit>().also { installer.gate = it }
        val viewModel = viewModel()

        viewModel.download(AiEngine.SUBJECTS)
        viewModel.download(AiEngine.SUBJECTS)

        assertEquals(EngineRow(AiEngine.SUBJECTS, EngineState.DOWNLOADING, progress = 0.5f), viewModel.state.value.subjects)
        gate.complete(Unit)
        assertEquals(EngineRow(AiEngine.SUBJECTS, EngineState.READY), viewModel.state.value.subjects)
        assertEquals(listOf(AiEngine.SUBJECTS), installer.installs, "one download, however many taps")
    }

    @Test
    fun aFailedDownloadSaysSo() = runTest {
        engines.states[AiEngine.FACES] = EngineStatus(EngineState.DOWNLOADABLE)
        installer.installResult = EngineStatus(EngineState.DOWNLOADABLE)
        val viewModel = viewModel()

        viewModel.messages.test {
            viewModel.download(AiEngine.FACES)
            assertEquals(AiOnPhoneMessage.DownloadFailed, awaitItem())
        }

        assertEquals(EngineRow(AiEngine.FACES, EngineState.DOWNLOADABLE), viewModel.state.value.faces, "still there to try again")
    }

    @Test
    fun unavailableRowsSayWhy() = runTest {
        engines.states[AiEngine.SUBJECTS] = EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.PLAY_SERVICES_MISSING)
        engines.states[AiEngine.SPEECH] = EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.ANDROID_TOO_OLD)
        engines.states[AiEngine.VOICES] = EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.NO_OFFLINE_VOICE)
        speech.languages = speech.languages.map { it.copy(state = EngineState.UNAVAILABLE) }
        voices.voiceList = VoiceList(engineName = "Speech engine", voices = emptyList())
        val viewModel = viewModel()

        viewModel.download(AiEngine.SUBJECTS)
        viewModel.downloadLanguage("ms-MY")

        val state = viewModel.state.value
        assertEquals(EngineRow(AiEngine.SUBJECTS, EngineState.UNAVAILABLE, UnavailableReason.PLAY_SERVICES_MISSING), state.subjects)
        assertEquals(UnavailableReason.ANDROID_TOO_OLD, state.speechUnavailable)
        assertEquals(VoicesRow("Speech engine", count = 0, state = EngineState.UNAVAILABLE, reason = UnavailableReason.NO_OFFLINE_VOICE), state.voices)
        assertTrue(installer.installs.isEmpty() && speech.requests.isEmpty(), "nothing to download")
    }

    @Test
    fun nanoRowShowsItsStatus() = runTest {
        assertEquals(
            EngineRow(AiEngine.GEMINI_NANO, EngineState.UNAVAILABLE, UnavailableReason.NOT_SUPPORTED),
            viewModel().state.value.nano,
            "not on this phone",
        )

        engines.states[AiEngine.GEMINI_NANO] = EngineStatus(EngineState.DOWNLOADABLE)

        assertEquals(EngineRow(AiEngine.GEMINI_NANO, EngineState.DOWNLOADABLE), viewModel().state.value.nano)
    }

    @Test
    fun downloadingNanoShowsProgress() = runTest {
        engines.states[AiEngine.GEMINI_NANO] = EngineStatus(EngineState.DOWNLOADABLE)
        val gate = CompletableDeferred<Unit>().also { installer.gate = it }
        val viewModel = viewModel()

        viewModel.download(AiEngine.GEMINI_NANO)

        assertEquals(EngineRow(AiEngine.GEMINI_NANO, EngineState.DOWNLOADING, progress = 0.5f), viewModel.state.value.nano)
        assertEquals(EngineRow(AiEngine.SUBJECTS, EngineState.READY), viewModel.state.value.subjects, "only the Nano row moves")
        gate.complete(Unit)
        assertEquals(EngineRow(AiEngine.GEMINI_NANO, EngineState.READY), viewModel.state.value.nano)
        assertEquals(listOf(AiEngine.GEMINI_NANO), installer.installs)
    }

    @Test
    fun aNanoDownloadThatFailsSaysSo() = runTest {
        engines.states[AiEngine.GEMINI_NANO] = EngineStatus(EngineState.DOWNLOADABLE)
        installer.installResult = EngineStatus(EngineState.DOWNLOADABLE)
        val viewModel = viewModel()

        viewModel.messages.test {
            viewModel.download(AiEngine.GEMINI_NANO)
            assertEquals(AiOnPhoneMessage.DownloadFailed, awaitItem())
        }

        assertEquals(EngineRow(AiEngine.GEMINI_NANO, EngineState.DOWNLOADABLE), viewModel.state.value.nano)
    }

    @Test
    fun aNanoNotOnThisPhoneIsNotDownloaded() = runTest {
        val viewModel = viewModel()

        viewModel.download(AiEngine.GEMINI_NANO)

        assertTrue(installer.installs.isEmpty())
    }

    @Test
    fun languagesDownloadOneByOne() = runTest {
        val gate = CompletableDeferred<Unit>().also { speech.gate = it }
        val viewModel = viewModel()

        viewModel.downloadLanguage("ms-MY")
        viewModel.downloadLanguage("id-ID")
        viewModel.downloadLanguage("ms-MY")

        assertEquals(listOf("download:ms-MY"), speech.requests)
        assertEquals(LanguageRow("ms-MY", EngineState.DOWNLOADING, progress = 0.5f), viewModel.state.value.speech[1])
        assertEquals(LanguageRow("id-ID", EngineState.DOWNLOADABLE, waiting = true), viewModel.state.value.speech[2])
        gate.complete(Unit)

        assertEquals(listOf("download:ms-MY", "download:id-ID"), speech.requests)
        assertEquals(List(3) { EngineState.READY }, viewModel.state.value.speech.map { it.state })
        assertTrue(viewModel.state.value.speech.none { it.waiting || it.progress != null })
    }

    @Test
    fun refreshLooksAgain() = runTest {
        voices.voiceList = VoiceList(engineName = "Speech engine", voices = emptyList())
        val viewModel = viewModel()

        // Back from Android's voice settings, with a voice added.
        voices.voiceList = VoiceList("Speech engine", listOf(OfflineVoice("en-gb-1", "en-GB", "English (United Kingdom) 1")))
        viewModel.refresh()

        assertEquals(1, viewModel.state.value.voices.count)
        assertEquals(2, engines.checks)
    }
}
