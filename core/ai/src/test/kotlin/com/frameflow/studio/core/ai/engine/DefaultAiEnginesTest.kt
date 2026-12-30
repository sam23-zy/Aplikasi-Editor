package com.frameflow.studio.core.ai.engine

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.TestInstaller
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ai.AiEngine
import com.frameflow.studio.core.model.ai.EngineState
import java.io.File
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
class DefaultAiEnginesTest {
    private val installer = TestInstaller()
    private val listener = TestListener()
    private val voices = TestVoices()
    private val engines = DefaultAiEngines(installer, listener, voices)

    @Test
    fun everyEngineHasAState() = runTest {
        val states = engines.states()

        assertEquals(AiEngine.entries.toSet(), states.keys)
        assertEquals(EngineStatus(EngineState.READY), states[AiEngine.ANALYSIS])
        assertEquals(EngineStatus(EngineState.READY), states[AiEngine.SUBJECTS])
        assertEquals(EngineStatus(EngineState.READY), states[AiEngine.FACES])
        assertEquals(EngineStatus(EngineState.READY), states[AiEngine.SPEECH])
        assertEquals(EngineStatus(EngineState.READY), states[AiEngine.VOICES])
    }

    @Test
    fun geminiNanoIsNotOnThisPhoneYet() = runTest {
        assertEquals(EngineState.UNAVAILABLE, engines.states()[AiEngine.GEMINI_NANO]?.state)
    }

    @Test
    fun speechTakesTheBestLanguage() = runTest {
        listener.states = listOf(EngineState.UNAVAILABLE, EngineState.DOWNLOADABLE, EngineState.DOWNLOADING)
        assertEquals(EngineStatus(EngineState.DOWNLOADING), engines.states()[AiEngine.SPEECH])

        listener.states = listOf(EngineState.DOWNLOADABLE, EngineState.READY, EngineState.UNAVAILABLE)
        assertEquals(EngineStatus(EngineState.READY), engines.states()[AiEngine.SPEECH])

        listener.states = listOf(EngineState.UNAVAILABLE, EngineState.DOWNLOADABLE)
        assertEquals(EngineStatus(EngineState.DOWNLOADABLE), engines.states()[AiEngine.SPEECH])

        listener.states = listOf(EngineState.UNAVAILABLE, EngineState.UNAVAILABLE)
        assertEquals(EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.NOT_SUPPORTED), engines.states()[AiEngine.SPEECH])
    }

    @Test
    @Config(sdk = [28])
    fun oldAndroidHasNoSpeech() = runTest {
        assertEquals(EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.ANDROID_TOO_OLD), engines.states()[AiEngine.SPEECH])
        assertEquals(0, listener.asked)
    }

    @Test
    fun noOfflineVoiceMeansNoVoices() = runTest {
        voices.list = VoiceList(engineName = "Speech", voices = emptyList())

        assertEquals(EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.NO_OFFLINE_VOICE), engines.states()[AiEngine.VOICES])
        assertEquals(1, voices.releases, "the engine is not kept running for a check")
    }

    @Test
    fun missingPlayServicesMakesSubjectsAndFacesUnavailable() = runTest {
        installer.status = EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.PLAY_SERVICES_MISSING)

        val states = engines.states()

        assertEquals(EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.PLAY_SERVICES_MISSING), states[AiEngine.SUBJECTS])
        assertEquals(EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.PLAY_SERVICES_MISSING), states[AiEngine.FACES])
        assertEquals(EngineStatus(EngineState.READY), states[AiEngine.ANALYSIS])
    }

    @Test
    fun aCheckThatThrowsIsUnavailable() = runTest {
        voices.fails = true

        assertEquals(EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.NOT_SUPPORTED), engines.states()[AiEngine.VOICES])
    }
}

/** Offers a language for each of [states]; [asked] counts the checks. */
internal class TestListener : SpeechListener {
    var states = listOf(EngineState.READY)
    var asked = 0

    override suspend fun languages(): List<SpeechLanguage> {
        asked++
        return states.mapIndexed { i, state -> SpeechLanguage("xx-$i", state) }
    }

    override suspend fun download(languageTag: String, onProgress: (Float) -> Unit): EngineState = EngineState.READY

    override suspend fun captions(projectId: String, document: ProjectDocument, languageTag: String, onProgress: (AiProgress) -> Unit): HeardResult =
        HeardResult.NoSpeech

    override suspend fun transcribe(uri: String, languageTag: String, onProgress: (AiProgress) -> Unit): HeardResult = HeardResult.NoSpeech
}

/** Offers [list]; [releases] counts the releases; throws on [voices] when [fails]. */
internal class TestVoices : VoiceMaker {
    var list = VoiceList(engineName = "Speech", voices = listOf(OfflineVoice("v", "en-US", "English (United States) 1")))
    var fails = false
    var releases = 0

    override suspend fun voices(): VoiceList {
        if (fails) throw IllegalStateException("The engine died")
        return list
    }

    override suspend fun speak(request: VoiceRequest) = Unit

    override fun stop() = Unit

    override suspend fun voiceover(projectId: String, request: VoiceRequest): VoiceResult = VoiceResult.Failed(AiFailure.ENGINE_UNAVAILABLE)

    override suspend fun toFile(request: VoiceRequest, target: File): Boolean = false

    override fun release() {
        releases++
    }
}
