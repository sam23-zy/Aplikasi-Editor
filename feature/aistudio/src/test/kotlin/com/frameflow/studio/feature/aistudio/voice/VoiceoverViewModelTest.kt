package com.frameflow.studio.feature.aistudio.voice

import app.cash.turbine.test
import com.frameflow.studio.core.ai.engine.OfflineVoice
import com.frameflow.studio.core.ai.engine.VoiceList
import com.frameflow.studio.core.ai.engine.VoiceRequest
import com.frameflow.studio.core.testing.FakeAppLocales
import com.frameflow.studio.core.testing.FakeVoiceMaker
import com.frameflow.studio.core.testing.MainDispatcherRule
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class VoiceoverViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val tmp = TemporaryFolder()

    private val voices = FakeVoiceMaker()
    private val locales = FakeAppLocales()
    private val music = FakeMusicFolder()

    /** Saves into a list, as Music/FRAMEFLOW would hold them; with no [room], nothing is saved. */
    private inner class FakeMusicFolder : MusicFolder {
        var room = true
        val saved = mutableListOf<Pair<String, Int>>()

        override fun newCacheFile(): File = tmp.newFile()

        override suspend fun save(file: File, displayName: String): Boolean {
            if (!room) return false
            saved += displayName to file.readBytes().size
            return true
        }
    }

    private fun TestScope.viewModel() = VoiceoverViewModel(voices, locales, music, appScope = backgroundScope)

    @Test
    fun thePhonesVoicesAreOfferedWithOneInTheAppsLanguage() = runTest {
        locales.appLanguage = "ms"
        val viewModel = viewModel()

        assertEquals(voices.voiceList, viewModel.uiState.value.voices)
        assertEquals("ms-my-1", viewModel.uiState.value.voiceId)
    }

    @Test
    fun saveToMusicWritesTheFile() = runTest {
        val viewModel = viewModel()

        viewModel.messages.test {
            viewModel.saveToMusic("Welcome to the bay at sunset", "en-us-1", speed = 1.1f, pitch = 1f)
            assertEquals(VoiceoverMessage.SavedToMusic, awaitItem())
        }

        assertEquals(listOf(VoiceRequest("Welcome to the bay at sunset", "en-us-1", 1.1f, 1f)), voices.spoken)
        assertEquals(listOf("Welcome to the bay.wav" to 44), music.saved, "named by its first words, the whole WAV")
        assertTrue(tmp.root.listFiles()!!.isEmpty(), "the copy in the cache is deleted")
        assertFalse(viewModel.uiState.value.saving)
    }

    @Test
    fun aFailedSaveSaysSo() = runTest {
        val viewModel = viewModel()

        viewModel.messages.test {
            voices.toFileResult = false
            viewModel.saveToMusic("Hello", "en-us-1", speed = 1f, pitch = 1f)
            assertEquals(VoiceoverMessage.SaveFailed, awaitItem(), "the voice could not be written")

            voices.toFileResult = true
            music.room = false
            viewModel.saveToMusic("Hello", "en-us-1", speed = 1f, pitch = 1f)
            assertEquals(VoiceoverMessage.SaveFailed, awaitItem(), "the gallery did not take it")
        }

        assertTrue(music.saved.isEmpty())
        assertTrue(tmp.root.listFiles()!!.isEmpty())
    }

    @Test
    fun aFileNameKeepsOutWhatFoldersCannotHold() = runTest {
        val viewModel = viewModel()

        viewModel.messages.test {
            viewModel.saveToMusic("Q&A: 1/2", "en-us-1", speed = 1f, pitch = 1f)
            awaitItem()
            viewModel.saveToMusic("///", "en-us-1", speed = 1f, pitch = 1f)
            awaitItem()
        }

        assertEquals(listOf("Q&A 1 2.wav", "Voiceover.wav"), music.saved.map { it.first })
    }

    @Test
    fun textOverTheLimitIsNotSaved() = runTest {
        val viewModel = viewModel()

        viewModel.saveToMusic("a".repeat(VoiceRequest.MAX_TEXT + 1), "en-us-1", speed = 1f, pitch = 1f)

        assertTrue(voices.spoken.isEmpty())
    }

    @Test
    fun previewSpeaksAndStops() = runTest {
        val viewModel = viewModel()
        voices.gate = CompletableDeferred()

        viewModel.previewVoiceover("Hello there", "ms-my-1", speed = 0.8f, pitch = 1f)
        assertTrue(viewModel.uiState.value.speaking)
        assertEquals("ms-my-1", viewModel.uiState.value.voiceId, "the voice heard is kept")

        viewModel.stopVoiceover()

        assertEquals(1, voices.stops)
        assertFalse(viewModel.uiState.value.speaking)
    }

    @Test
    fun noVoiceIsSaidAndLookedForAgainOnReturn() = runTest {
        voices.voiceList = VoiceList(engineName = null, voices = emptyList())
        val viewModel = viewModel()
        assertEquals(emptyList(), viewModel.uiState.value.voices!!.voices)

        // Back from Android's voice settings, with a voice installed.
        voices.voiceList = VoiceList("Speech", listOf(OfflineVoice("en-gb-1", "en-GB", "English (United Kingdom) 1")))
        viewModel.loadVoices()

        assertEquals("en-gb-1", viewModel.uiState.value.voiceId)
    }
}
