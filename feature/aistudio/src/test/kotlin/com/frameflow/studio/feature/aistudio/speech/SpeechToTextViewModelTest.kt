package com.frameflow.studio.feature.aistudio.speech

import app.cash.turbine.test
import com.frameflow.studio.core.ai.cloud.CloudJobKind
import com.frameflow.studio.core.ai.cloud.CloudJobs
import com.frameflow.studio.core.ai.cloud.CloudOutcome
import com.frameflow.studio.core.ai.cloud.CloudOutput
import com.frameflow.studio.core.ai.engine.AiFailure
import com.frameflow.studio.core.ai.engine.AiProgress
import com.frameflow.studio.core.ai.engine.HeardResult
import com.frameflow.studio.core.ai.engine.HeardWord
import com.frameflow.studio.core.ai.engine.SpeechLanguage
import com.frameflow.studio.core.ai.speech.CaptionCues
import com.frameflow.studio.core.ai.speech.Paragraph
import com.frameflow.studio.core.model.Srt
import com.frameflow.studio.core.model.ai.AiProviderId.GROQ
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.EngineState
import com.frameflow.studio.core.model.ai.HearWith
import com.frameflow.studio.core.model.ai.KeyState
import com.frameflow.studio.core.testing.FakeAppLocales
import com.frameflow.studio.core.testing.FakeCloudListener
import com.frameflow.studio.core.testing.FakeDocumentStreams
import com.frameflow.studio.core.testing.FakeSpeechListener
import com.frameflow.studio.core.testing.MainDispatcherRule
import com.frameflow.studio.core.testing.TestCloudAccounts
import com.frameflow.studio.core.testing.testCloudJobs
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SpeechToTextViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val tmp = TemporaryFolder()

    private val speech = FakeSpeechListener()
    private val cloudListener = FakeCloudListener()
    private var cloud: TestCloudAccounts? = null
    private var jobs: CloudJobs? = null

    private fun TestScope.eager() = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + Job(backgroundScope.coroutineContext.job))

    private fun TestScope.cloud(): TestCloudAccounts = cloud ?: TestCloudAccounts(eager(), tmp.newFolder("cloud")).also { cloud = it }

    private fun TestScope.jobs(): CloudJobs = jobs ?: testCloudJobs(eager(), File(tmp.root, "ai-results"), gate = cloud().accounts).also { jobs = it }
    private val locales = FakeAppLocales()
    private val documents = FakeDocumentStreams()

    /** Two sentences, the second after a pause of two seconds: two paragraphs. */
    private val words = listOf(
        HeardWord("Hello", 0, 400_000),
        HeardWord("there.", 400_000, 900_000),
        HeardWord("Second", 2_900_000, 3_300_000),
        HeardWord("part", 3_300_000, 3_700_000),
    )

    private val file = "content://files/talk.m4a"

    private fun TestScope.viewModel() =
        SpeechToTextViewModel(
            speech,
            locales,
            documents,
            cloudListener = cloudListener,
            jobs = jobs(),
            keys = cloud().vault,
            gate = cloud().accounts,
            appScope = eager(),
            io = UnconfinedTestDispatcher(testScheduler),
        )

    private val groqHeard = CloudOutcome.Ok(HeardResult.Heard(listOf(HeardWord("Selamat", 0, 400_000), HeardWord("pagi.", 400_000, 800_000)), 1_000_000))

    @Test
    fun aGroqTranscriptIsShown() = runTest {
        cloud().connect(GROQ)
        cloudListener.outcome = groqHeard
        val viewModel = viewModel()

        viewModel.chooseHearWith(HearWith.GROQ)
        viewModel.chooseLanguage("ms-MY")
        viewModel.chooseFile(file)
        advanceUntilIdle()

        assertEquals(listOf("transcribe:$file:ms-MY"), cloudListener.calls)
        assertTrue(speech.requests.isEmpty(), "nothing is heard on the phone")
        assertEquals(SpeechToTextPhase.Done(listOf(Paragraph(0, "Selamat pagi."))), viewModel.uiState.value.phase)
        assertEquals("0:00  Selamat pagi.", viewModel.textFile())
        assertTrue(jobs().jobs.value.isEmpty(), "shown once, then let go")
    }

    @Test
    fun groqAsksBeforeSendingTheFile() = runTest {
        cloud().vault.save(GROQ, TestCloudAccounts.KEYS.getValue(GROQ))
        cloudListener.outcome = groqHeard
        val viewModel = viewModel()
        viewModel.chooseHearWith(HearWith.GROQ)

        viewModel.chooseFile(file)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.consent)
        assertTrue(cloudListener.calls.isEmpty())

        viewModel.allow()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.consent)
        assertEquals(1, cloudListener.calls.size)
        assertIs<SpeechToTextPhase.Done>(viewModel.uiState.value.phase)
    }

    @Test
    fun refusingKeepsWhatWasThere() = runTest {
        cloud().vault.save(GROQ, TestCloudAccounts.KEYS.getValue(GROQ))
        speech.transcribeResult = HeardResult.Heard(words, lengthUs = 10_000_000)
        val viewModel = viewModel()
        viewModel.chooseFile(file)
        val heard = viewModel.textFile()

        viewModel.chooseHearWith(HearWith.GROQ)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.consent, "the same file, with Groq this time")
        viewModel.refuse()

        assertFalse(viewModel.uiState.value.consent)
        assertTrue(cloudListener.calls.isEmpty())
        assertIs<SpeechToTextPhase.Done>(viewModel.uiState.value.phase)
        assertEquals(heard, viewModel.textFile())
    }

    @Test
    fun returningShowsTheRunningTranscript() = runTest {
        cloud().connect(GROQ)
        cloudListener.gate = CompletableDeferred()
        cloudListener.outcome = groqHeard
        jobs().start("transcript", CloudJobKind.TRANSCRIPT, GROQ, note = file) {
            when (val heard = cloudListener.transcribe(file, null) { progress(0.5f) }) {
                is CloudOutcome.Ok -> CloudOutcome.Ok(CloudOutput.Heard(heard.value))
                is CloudOutcome.Failed -> heard
            }
        }

        val viewModel = viewModel()
        advanceUntilIdle()

        val listening = assertIs<SpeechToTextPhase.Listening>(viewModel.uiState.value.phase)
        assertEquals(GROQ, listening.provider)
        cloudListener.gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(SpeechToTextPhase.Done(listOf(Paragraph(0, "Selamat pagi."))), viewModel.uiState.value.phase)
    }

    @Test
    fun cancelSaysGroqMayStillCount() = runTest {
        cloud().connect(GROQ)
        cloudListener.gate = CompletableDeferred()
        val viewModel = viewModel()
        viewModel.chooseHearWith(HearWith.GROQ)
        viewModel.chooseFile(file)
        advanceUntilIdle()
        assertIs<SpeechToTextPhase.Listening>(viewModel.uiState.value.phase)

        viewModel.messages.test {
            viewModel.cancel()
            advanceUntilIdle()
            assertEquals(SpeechToTextMessage.Stopped(GROQ), awaitItem())
        }
        assertEquals(SpeechToTextPhase.Choosing, viewModel.uiState.value.phase)
    }

    @Test
    fun aGroqFailureSaysWhyAndCanBeTriedAgain() = runTest {
        cloud().connect(GROQ)
        cloudListener.outcome = CloudOutcome.Failed(CloudError.KeyRejected)
        val viewModel = viewModel()
        viewModel.chooseHearWith(HearWith.GROQ)
        viewModel.chooseFile(file)
        advanceUntilIdle()

        assertEquals(SpeechToTextPhase.CloudFailed(CloudError.KeyRejected), viewModel.uiState.value.phase)

        cloudListener.outcome = groqHeard
        viewModel.retry()
        advanceUntilIdle()
        assertIs<SpeechToTextPhase.Done>(viewModel.uiState.value.phase)
        assertEquals(2, cloudListener.calls.size)
    }

    @Test
    fun withoutAKeyGroqSaysWhereToAddOne() = runTest {
        val viewModel = viewModel()
        viewModel.chooseHearWith(HearWith.GROQ)
        assertEquals(KeyState.NOT_SET, viewModel.uiState.value.groqKey)

        viewModel.chooseFile(file)
        advanceUntilIdle()

        assertEquals(SpeechToTextPhase.CloudFailed(CloudError.NoKey), viewModel.uiState.value.phase)
        assertTrue(cloudListener.calls.isEmpty())
    }

    @Test
    fun groqCanTellTheLanguageItself() = runTest {
        cloud().connect(GROQ)
        cloudListener.outcome = groqHeard
        speech.languages = listOf(SpeechLanguage("en-US", EngineState.READY), SpeechLanguage("fr-FR", EngineState.UNAVAILABLE))
        val viewModel = viewModel()
        viewModel.chooseHearWith(HearWith.GROQ)

        viewModel.chooseLanguage(null)
        assertEquals(null, viewModel.uiState.value.selected)
        viewModel.chooseFile(file)
        advanceUntilIdle()

        assertEquals(listOf("transcribe:$file:null"), cloudListener.calls)
        viewModel.chooseHearWith(HearWith.PHONE)
        assertEquals("en-US", viewModel.uiState.value.selected, "the phone listens in a language it has")
    }

    @Test
    fun groqIsTheDefaultWhenThePhoneCannotListen() = runTest {
        cloud().connect(GROQ)
        speech.languages = listOf(SpeechLanguage("fr-FR", EngineState.UNAVAILABLE))
        val viewModel = viewModel()
        advanceUntilIdle()

        assertEquals(HearWith.GROQ, viewModel.uiState.value.hearWith)
        assertEquals(KeyState.SAVED, viewModel.uiState.value.groqKey)
    }

    @Test
    fun thePhoneIsTheDefaultWhenItCanListen() = runTest {
        cloud().connect(GROQ)
        val viewModel = viewModel()
        advanceUntilIdle()

        assertEquals(HearWith.PHONE, viewModel.uiState.value.hearWith)
    }

    @Test
    fun aFileIsHeardIntoParagraphs() = runTest {
        speech.transcribeResult = HeardResult.Heard(words, lengthUs = 10_000_000)
        val viewModel = viewModel()
        assertEquals(SpeechToTextPhase.Choosing, viewModel.uiState.value.phase)

        viewModel.chooseFile(file)

        assertEquals(listOf("transcribe:$file:en-US"), speech.requests)
        assertEquals(
            SpeechToTextPhase.Done(listOf(Paragraph(0, "Hello there."), Paragraph(2_900_000, "Second part"))),
            viewModel.uiState.value.phase,
        )
        assertEquals("0:00  Hello there.\n\n0:02  Second part", viewModel.textFile())
    }

    @Test
    fun noSpeechSaysSo() = runTest {
        val viewModel = viewModel()

        viewModel.chooseFile(file)
        assertEquals(SpeechToTextPhase.NoSpeech, viewModel.uiState.value.phase)

        // Only blanks heard is no speech either.
        speech.transcribeResult = HeardResult.Heard(listOf(HeardWord(" ", 0, 300_000)), lengthUs = 10_000_000)
        viewModel.chooseFile(file)
        assertEquals(SpeechToTextPhase.NoSpeech, viewModel.uiState.value.phase)
    }

    @Test
    fun tooLongSaysTheLimit() = runTest {
        speech.transcribeResult = HeardResult.TooLong
        val viewModel = viewModel()

        viewModel.chooseFile(file)

        assertEquals(SpeechToTextPhase.TooLong, viewModel.uiState.value.phase)
    }

    @Test
    fun aFailureSaysWhyAndCanBeTriedAgain() = runTest {
        speech.transcribeResult = HeardResult.Failed(AiFailure.DOWNLOAD_FAILED)
        val viewModel = viewModel()

        viewModel.chooseFile(file)
        assertEquals(SpeechToTextPhase.Failed(AiFailure.DOWNLOAD_FAILED), viewModel.uiState.value.phase)

        speech.transcribeResult = HeardResult.Heard(words, lengthUs = 10_000_000)
        viewModel.retry()

        assertIs<SpeechToTextPhase.Done>(viewModel.uiState.value.phase)
        assertEquals(listOf("transcribe:$file:en-US", "transcribe:$file:en-US"), speech.requests, "the same file again")
    }

    @Test
    fun listeningShowsHowFarItHasCome() = runTest {
        val gate = CompletableDeferred<Unit>().also { speech.gate = it }
        speech.gateProgress = AiProgress.Working(0.5f)
        val viewModel = viewModel()

        viewModel.chooseFile(file)
        assertEquals(SpeechToTextPhase.Listening(0.5f, downloading = false), viewModel.uiState.value.phase)

        gate.complete(Unit)
        speech.gate = CompletableDeferred()
        speech.gateProgress = AiProgress.Downloading(0.4f)
        viewModel.chooseFile(file)

        assertEquals(SpeechToTextPhase.Listening(0.4f, downloading = true), viewModel.uiState.value.phase)
    }

    @Test
    fun cancelGoesBackToChoosing() = runTest {
        speech.transcribeResult = HeardResult.Heard(words, lengthUs = 10_000_000)
        val gate = CompletableDeferred<Unit>().also { speech.gate = it }
        val viewModel = viewModel()
        viewModel.chooseFile(file)
        assertIs<SpeechToTextPhase.Listening>(viewModel.uiState.value.phase)

        viewModel.cancel()
        gate.complete(Unit)

        assertEquals(SpeechToTextPhase.Choosing, viewModel.uiState.value.phase)
    }

    @Test
    fun subtitlesFollowTheCueRules() = runTest {
        speech.transcribeResult = HeardResult.Heard(words, lengthUs = 10_000_000)
        val viewModel = viewModel()

        viewModel.chooseFile(file)

        assertEquals(Srt.write(CaptionCues.group(words)), viewModel.subtitleFile())
        assertEquals(2, CaptionCues.group(words).size, "a sentence ends a cue")
        assertEquals("1", viewModel.subtitleFile().lines().first())
    }

    @Test
    fun theLanguageCanBeChanged() = runTest {
        locales.appLanguage = "ms"
        speech.transcribeResult = HeardResult.Heard(words, lengthUs = 10_000_000)
        val viewModel = viewModel()
        assertEquals("ms-MY", viewModel.uiState.value.selected, "the app's language first")
        assertEquals(listOf("en-US", "ms-MY", "id-ID"), viewModel.uiState.value.languages.map { it.tag })

        viewModel.chooseLanguage("id-ID")
        viewModel.chooseFile(file)
        assertEquals("transcribe:$file:id-ID", speech.requests.last())

        // Heard in the wrong language: choosing another listens to the same file again.
        viewModel.chooseLanguage("en-US")

        assertEquals("en-US", viewModel.uiState.value.selected)
        assertEquals(listOf("transcribe:$file:id-ID", "transcribe:$file:en-US"), speech.requests)
    }

    @Test
    fun aModelDownloadedToListenIsReadyAfterwards() = runTest {
        speech.transcribeResult = HeardResult.Heard(words, lengthUs = 10_000_000)
        val gate = CompletableDeferred<Unit>().also { speech.gate = it }
        val viewModel = viewModel()
        viewModel.chooseLanguage("ms-MY")
        viewModel.chooseFile(file)

        // The listener downloads the Malay model before it listens.
        speech.languages = speech.languages.map { if (it.tag == "ms-MY") it.copy(state = EngineState.READY) else it }
        gate.complete(Unit)

        assertEquals(EngineState.READY, viewModel.uiState.value.languages.single { it.tag == "ms-MY" }.state)
        assertEquals("ms-MY", viewModel.uiState.value.selected)
    }

    @Test
    fun aLanguageNotOnThisPhoneIsNotOffered() = runTest {
        speech.languages = listOf(SpeechLanguage("en-US", EngineState.READY), SpeechLanguage("fr-FR", EngineState.UNAVAILABLE))
        val viewModel = viewModel()

        assertEquals(listOf("en-US"), viewModel.uiState.value.languages.map { it.tag })
        viewModel.chooseLanguage("fr-FR")

        assertEquals("en-US", viewModel.uiState.value.selected)
    }

    @Test
    fun theTextAndTheSubtitlesAreSavedWhereChosen() = runTest {
        speech.transcribeResult = HeardResult.Heard(words, lengthUs = 10_000_000)
        val viewModel = viewModel()
        viewModel.chooseFile(file)

        viewModel.messages.test {
            viewModel.saveText("content://saved/talk.txt")
            assertEquals(SpeechToTextMessage.Saved, awaitItem())
            viewModel.saveSubtitles("content://saved/talk.srt")
            assertEquals(SpeechToTextMessage.Saved, awaitItem())

            documents.unavailable += "content://saved/locked.txt"
            viewModel.saveText("content://saved/locked.txt")
            assertEquals(SpeechToTextMessage.SaveFailed, awaitItem())
        }

        assertEquals(viewModel.textFile(), documents.text("content://saved/talk.txt"))
        assertEquals(viewModel.subtitleFile(), documents.text("content://saved/talk.srt"))
    }
}
