package com.frameflow.studio.feature.aistudio.generate

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.frameflow.studio.core.ai.cloud.CloudJobKind
import com.frameflow.studio.core.ai.cloud.CloudJobState
import com.frameflow.studio.core.ai.cloud.CloudJobs
import com.frameflow.studio.core.ai.cloud.CloudOutcome
import com.frameflow.studio.core.ai.cloud.CloudOutput
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.media.audio.AudioPreviewFactory
import com.frameflow.studio.core.media.export.SavedKind
import com.frameflow.studio.core.model.ai.AiProviderId.STABILITY
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.KeyState
import com.frameflow.studio.core.testing.FakeAudioPreview
import com.frameflow.studio.core.testing.FakeMusicMaker
import com.frameflow.studio.core.testing.MainDispatcherRule
import com.frameflow.studio.core.testing.MusicCall
import com.frameflow.studio.core.testing.TestCloudAccounts
import com.frameflow.studio.core.testing.testCloudJobs
import com.frameflow.studio.core.ui.report.ReportFeature
import com.frameflow.studio.core.ui.report.ReportSubject
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class MusicViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val tmp = TemporaryFolder()

    private val maker = FakeMusicMaker()
    private val saver = FakeResultSaver()
    private val preview = FakeAudioPreview()
    private val clock = Clock { NOW }
    private var cloud: TestCloudAccounts? = null
    private var jobs: CloudJobs? = null

    private fun TestScope.eager() = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + Job(backgroundScope.coroutineContext.job))

    private fun TestScope.cloud(): TestCloudAccounts = cloud ?: TestCloudAccounts(eager(), tmp.newFolder("cloud")).also { cloud = it }

    private fun TestScope.jobs(): CloudJobs = jobs ?: testCloudJobs(eager(), resultsDir, gate = cloud().accounts).also { jobs = it }

    private val resultsDir get() = File(tmp.root, "ai-results")

    private fun TestScope.newViewModel() =
        MusicViewModel(jobs(), maker, cloud().vault, cloud().accounts, saver, AudioPreviewFactory { preview }, clock, eager())

    /** A view model with the Stability key saved and sending allowed. */
    private suspend fun TestScope.connected(): MusicViewModel {
        cloud().connect(STABILITY)
        return newViewModel()
    }

    /** A view model holding music made from "calm piano", waiting to be saved. */
    private suspend fun TestScope.withMusic(): MusicViewModel {
        val vm = connected()
        vm.setPrompt("calm piano")
        advanceUntilIdle()
        vm.make()
        advanceUntilIdle()
        assertIs<CloudJobState.Done>(vm.uiState.value.job!!.state)
        return vm
    }

    private fun resultFiles(): List<File> = resultsDir.listFiles().orEmpty().toList()

    /** The uri the preview is given for the music made. */
    private fun resultUri(): String = resultFiles().single().toURI().toString()

    @Test
    fun theLengthStaysBetween5And180Seconds() = runTest {
        val vm = newViewModel()
        assertEquals(30, vm.uiState.value.seconds)

        vm.setSeconds(2)
        assertEquals(5, vm.uiState.value.seconds)
        vm.setSeconds(400)
        assertEquals(180, vm.uiState.value.seconds)
        vm.setSeconds(75)
        assertEquals(75, vm.uiState.value.seconds)
    }

    @Test
    fun makingAsksBeforeSending() = runTest {
        cloud().vault.save(STABILITY, TestCloudAccounts.KEYS.getValue(STABILITY))
        val vm = newViewModel()
        vm.setPrompt("calm piano")
        advanceUntilIdle()

        vm.make()
        advanceUntilIdle()

        assertTrue(vm.uiState.value.consent)
        assertTrue(maker.calls.isEmpty())

        vm.allow()
        advanceUntilIdle()

        assertFalse(vm.uiState.value.consent)
        assertEquals(listOf("calm piano"), maker.calls.map { it.prompt })
    }

    @Test
    fun refusingSendsNothing() = runTest {
        cloud().vault.save(STABILITY, TestCloudAccounts.KEYS.getValue(STABILITY))
        val vm = newViewModel()
        vm.setPrompt("calm piano")
        advanceUntilIdle()
        vm.make()
        advanceUntilIdle()

        vm.refuse()
        advanceUntilIdle()

        assertFalse(vm.uiState.value.consent)
        assertTrue(maker.calls.isEmpty())
        assertNull(vm.uiState.value.job)
    }

    @Test
    fun theWordsAndTheLengthChosenAreSent() = runTest {
        val vm = connected()
        vm.setPrompt("  slow lo-fi beat with warm vinyl crackle and soft keys  ")
        vm.setSeconds(45)
        advanceUntilIdle()

        vm.make()
        advanceUntilIdle()

        assertEquals(listOf(MusicCall("slow lo-fi beat with warm vinyl crackle and soft keys", 45)), maker.calls)
        val job = vm.uiState.value.job!!
        assertEquals("slow lo-fi beat with warm vinyl crackle", job.title)
        assertEquals(CloudJobKind.MUSIC, job.kind)
        assertEquals(STABILITY, job.provider)
    }

    @Test
    fun theResultIsPreviewedThenSavedToMusic() = runTest {
        val vm = withMusic()

        vm.play()
        assertEquals(listOf(resultUri()), preview.played)
        assertTrue(vm.uiState.value.playing)

        vm.save()
        advanceUntilIdle()

        assertTrue(vm.uiState.value.saved)
        assertFalse(vm.uiState.value.playing)
        assertTrue(preview.stops > 0, "the preview stops before its file goes")
        assertNull(vm.uiState.value.job)
        val saved = saver.saved.single()
        assertEquals(SavedKind.AUDIO, saved.kind)
        assertEquals("audio/mpeg", saved.mimeType)
        assertTrue(Regex("""FRAMEFLOW-music-\d{8}-\d{6}\.mp3""").matches(saved.displayName), saved.displayName)
        assertEquals(emptyList(), resultFiles(), "the copy in the results folder goes once it is saved")
    }

    @Test
    fun stopEndsThePreview() = runTest {
        val vm = withMusic()
        vm.play()

        vm.stop()

        assertFalse(vm.uiState.value.playing)
        assertEquals(1, preview.stops)
    }

    @Test
    fun aSaveThatFailsKeepsTheResult() = runTest {
        val vm = withMusic()
        saver.fails = true

        vm.save()
        advanceUntilIdle()

        assertEquals(GenerateMessage.SaveFailed, vm.messages.first())
        assertIs<CloudJobState.Done>(vm.uiState.value.job!!.state)
        assertFalse(vm.uiState.value.saved)
        assertFalse(vm.uiState.value.saving)
        assertEquals(1, resultFiles().size)
    }

    @Test
    fun discardStopsThePreviewAndRemovesTheFile() = runTest {
        val vm = withMusic()
        vm.play()

        vm.discard()
        advanceUntilIdle()

        assertNull(vm.uiState.value.job)
        assertFalse(vm.uiState.value.playing)
        assertEquals(emptyList(), resultFiles())
        assertTrue(saver.saved.isEmpty())
    }

    @Test
    fun makingAgainClearsTheSavedLine() = runTest {
        val vm = withMusic()
        vm.save()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.saved)

        vm.make()
        advanceUntilIdle()

        assertFalse(vm.uiState.value.saved)
        assertEquals(2, maker.calls.size)
    }

    @Test
    fun aResultWaitsToBeSavedOrDiscardedBeforeAnother() = runTest {
        val vm = withMusic()

        assertFalse(vm.uiState.value.canMake)
        vm.make()
        advanceUntilIdle()

        assertEquals(1, maker.calls.size)
        assertEquals(1, resultFiles().size)
    }

    @Test
    fun aFailureSaysWhyAndKeepsTheWords() = runTest {
        maker.outcome = CloudOutcome.Failed(CloudError.NoCredits)
        val vm = connected()
        vm.setPrompt("calm piano")
        advanceUntilIdle()

        vm.make()
        advanceUntilIdle()

        assertEquals(GenerateMessage.Failed(CloudError.NoCredits, STABILITY), vm.messages.first())
        assertNull(vm.uiState.value.job)
        assertEquals("calm piano", vm.uiState.value.prompt)
        advanceUntilIdle()
        assertTrue(jobs().jobs.value.isEmpty())
    }

    @Test
    fun cancelSaysStabilityMayStillCount() = runTest {
        maker.gate = CompletableDeferred()
        val vm = connected()
        vm.setPrompt("calm piano")
        advanceUntilIdle()
        vm.make()
        advanceUntilIdle()
        assertIs<CloudJobState.Running>(vm.uiState.value.job!!.state)

        vm.cancel()
        advanceUntilIdle()

        assertEquals(GenerateMessage.Stopped(STABILITY), vm.messages.first())
        assertNull(vm.uiState.value.job)
    }

    @Test
    fun withoutAKeyNothingCanBeMade() = runTest {
        val vm = newViewModel()
        vm.setPrompt("calm piano")
        advanceUntilIdle()

        assertEquals(KeyState.NOT_SET, vm.uiState.value.key)
        assertFalse(vm.uiState.value.canMake)
        vm.make()
        advanceUntilIdle()
        assertTrue(maker.calls.isEmpty())
    }

    @Test
    fun aLongPromptIsCutAt1000() = runTest {
        val vm = newViewModel()

        vm.setPrompt("a".repeat(1200))

        assertEquals(1000, vm.uiState.value.prompt.length)
    }

    @Test
    fun thePreviewIsLetGoWhenTheScreenCloses() = runTest {
        val store = ViewModelStore()
        val factory = viewModelFactory { initializer { newViewModel() } }
        ViewModelProvider.create(store, factory)[MusicViewModel::class]

        store.clear()

        assertTrue(preview.released)
    }

    @Test
    fun aReportNamesTheWordsTheMusicWasMadeFrom() = runTest {
        val vm = connected()
        vm.setPrompt("  slow lo-fi beat with warm vinyl crackle and soft keys  ")
        advanceUntilIdle()
        assertNull(vm.uiState.value.report, "nothing to report before music is made")

        vm.make()
        advanceUntilIdle()
        vm.setPrompt("loud drums")

        assertEquals(
            ReportSubject(ReportFeature.MUSIC, "Stability AI", "Stable Audio 2.5", "slow lo-fi beat with warm vinyl crackle and soft keys"),
            vm.uiState.value.report,
        )
    }

    @Test
    fun musicMadeBeforeTheScreenOpenedIsReportedByItsTitle() = runTest {
        val vm = connected()
        vm.setPrompt("slow lo-fi beat with warm vinyl crackle and soft keys")
        advanceUntilIdle()
        vm.make()
        advanceUntilIdle()

        val reopened = newViewModel()
        advanceUntilIdle()

        assertEquals(
            ReportSubject(ReportFeature.MUSIC, "Stability AI", "Stable Audio 2.5", "slow lo-fi beat with warm vinyl crackle"),
            reopened.uiState.value.report,
        )
    }

    private companion object {
        /** 2026-12-25 10:00 UTC. */
        const val NOW = 1_798_192_800_000L
    }
}
