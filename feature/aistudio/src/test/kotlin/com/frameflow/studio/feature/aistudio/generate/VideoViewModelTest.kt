package com.frameflow.studio.feature.aistudio.generate

import com.frameflow.studio.core.ai.cloud.CloudJobKind
import com.frameflow.studio.core.ai.cloud.CloudJobState
import com.frameflow.studio.core.ai.cloud.CloudJobs
import com.frameflow.studio.core.ai.cloud.CloudOutcome
import com.frameflow.studio.core.ai.cloud.CloudStart
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.data.importing.ImportMediaUseCase
import com.frameflow.studio.core.media.export.SavedKind
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ai.AiProviderId.GEMINI
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.KeyState
import com.frameflow.studio.core.model.ai.VideoAspect
import com.frameflow.studio.core.testing.FakeMediaProbe
import com.frameflow.studio.core.testing.FakeProjectRepository
import com.frameflow.studio.core.testing.FakeSettingsRepository
import com.frameflow.studio.core.testing.FakeThumbnailGenerator
import com.frameflow.studio.core.testing.FakeVideoMaker
import com.frameflow.studio.core.testing.MainDispatcherRule
import com.frameflow.studio.core.testing.TestCloudAccounts
import com.frameflow.studio.core.testing.VideoCall
import com.frameflow.studio.core.testing.testCloudJobs
import com.frameflow.studio.core.testing.testVeoModelStore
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
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class VideoViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val tmp = TemporaryFolder()

    private val maker = FakeVideoMaker()
    private val saver = FakeResultSaver()
    private val probe = FakeMediaProbe()
    private val projects = FakeProjectRepository()
    private var nextId = 0
    private val clock = Clock { NOW }
    private val importer = ImportMediaUseCase(probe, FakeThumbnailGenerator(), projects, FakeSettingsRepository(), IdGenerator { "id${++nextId}" }, clock)
    private val store = testVeoModelStore(clock)
    private var cloud: TestCloudAccounts? = null
    private var jobs: CloudJobs? = null

    private fun TestScope.eager() = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + Job(backgroundScope.coroutineContext.job))

    private fun TestScope.cloud(): TestCloudAccounts = cloud ?: TestCloudAccounts(eager(), tmp.newFolder("cloud")).also { cloud = it }

    private fun TestScope.jobs(): CloudJobs = jobs ?: testCloudJobs(eager(), resultsDir, gate = cloud().accounts).also { jobs = it }

    private val resultsDir get() = File(tmp.root, "ai-results")

    private fun TestScope.newViewModel(fromPhoto: Boolean = false) =
        VideoViewModel(fromPhoto, jobs(), maker, store, cloud().vault, cloud().accounts, saver, importer, clock, eager())

    /** A view model with the Gemini key saved and sending allowed, and [prompt] written. */
    private suspend fun TestScope.connected(fromPhoto: Boolean = false, prompt: String = "waves at dusk"): VideoViewModel {
        cloud().connect(GEMINI)
        return newViewModel(fromPhoto).also {
            it.setPrompt(prompt)
            advanceUntilIdle()
        }
    }

    private fun resultFiles(): List<String> = resultsDir.list().orEmpty().toList()

    @Test
    fun photoToVideoNeedsAPhoto() = runTest {
        val vm = connected(fromPhoto = true)

        assertTrue(vm.uiState.value.fromPhoto)
        assertFalse(vm.uiState.value.canMake)
        vm.make()
        advanceUntilIdle()
        assertTrue(maker.calls.isEmpty())

        vm.choosePhoto("content://media/picker/0/photo/7")
        assertTrue(vm.uiState.value.canMake)
        vm.make()
        advanceUntilIdle()

        assertEquals("content://media/picker/0/photo/7", maker.calls.single().photoUri)
    }

    @Test
    fun videoGenerationSendsNoPhoto() = runTest {
        val vm = connected()

        assertTrue(vm.uiState.value.canMake)
        vm.make()
        advanceUntilIdle()

        assertNull(maker.calls.single().photoUri)
    }

    @Test
    fun theNewestModelIsUsedUnlessAnotherIsChosen() = runTest {
        val vm = connected()
        vm.make()
        advanceUntilIdle()
        assertEquals(FakeVideoMaker.NEWEST.name, maker.calls.last().model)
        vm.discard()
        advanceUntilIdle()

        vm.openModels()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.pickingModel)
        assertEquals(listOf(FakeVideoMaker.FAST, FakeVideoMaker.NEWEST), vm.uiState.value.models)
        vm.chooseModel(FakeVideoMaker.FAST)
        advanceUntilIdle()
        assertFalse(vm.uiState.value.pickingModel)
        assertEquals(FakeVideoMaker.FAST.name, store.choice.first(), "kept for next time")
        vm.make()
        advanceUntilIdle()

        assertEquals(FakeVideoMaker.FAST.name, maker.calls.last().model)
    }

    @Test
    fun choosingNewestAgainForgetsThePick() = runTest {
        store.choose(FakeVideoMaker.FAST.name)
        val vm = connected()
        assertEquals(FakeVideoMaker.FAST.name, vm.uiState.value.choice)

        vm.chooseModel(null)
        advanceUntilIdle()

        assertNull(store.choice.first())
        assertNull(vm.uiState.value.choice)
    }

    @Test
    fun aPickNoLongerListedIsForgotten() = runTest {
        store.choose("models/veo-2.0-generate-001")
        val vm = connected()

        vm.openModels()
        advanceUntilIdle()

        assertNull(vm.uiState.value.choice)
        assertNull(store.choice.first())
    }

    @Test
    fun noModelSaysSo() = runTest {
        maker.models = CloudOutcome.Ok(emptyList())
        val vm = connected()

        vm.make()
        advanceUntilIdle()

        assertEquals(GenerateMessage.NoModel, vm.messages.first())
        assertTrue(maker.calls.isEmpty())
        assertNull(vm.uiState.value.job)
        assertTrue(vm.uiState.value.canMake, "it can be tried again")
    }

    @Test
    fun aModelsListThatCannotBeReadSaysWhy() = runTest {
        maker.models = CloudOutcome.Failed(CloudError.KeyRejected)
        val vm = connected()

        vm.openModels()
        advanceUntilIdle()

        assertEquals(GenerateMessage.Failed(CloudError.KeyRejected, GEMINI), vm.messages.first())
        assertFalse(vm.uiState.value.pickingModel)
        assertFalse(vm.uiState.value.loadingModels)
    }

    @Test
    fun theShapeAndLengthAreSent() = runTest {
        val vm = connected()
        vm.setAspect(VideoAspect.TALL)
        vm.setSeconds(4)
        vm.setSeconds(5)

        assertEquals(4, vm.uiState.value.seconds, "only 4, 6 or 8 seconds")
        vm.make()
        advanceUntilIdle()

        assertEquals(VideoCall(FakeVideoMaker.NEWEST.name, "waves at dusk", null, VideoAspect.TALL, 4), maker.calls.single())
        val job = vm.uiState.value.job!!
        assertEquals(CloudJobKind.VIDEO, job.kind)
        assertEquals(GEMINI, job.provider)
        assertEquals("waves at dusk", job.title)
    }

    @Test
    fun makingAsksBeforeSending() = runTest {
        cloud().vault.save(GEMINI, TestCloudAccounts.KEYS.getValue(GEMINI))
        maker.models = CloudOutcome.Failed(CloudError.NeedsConsent)
        val vm = newViewModel()
        vm.setPrompt("waves")
        advanceUntilIdle()

        vm.make()
        advanceUntilIdle()

        assertTrue(vm.uiState.value.consent)
        assertTrue(maker.calls.isEmpty())

        maker.models = CloudOutcome.Ok(listOf(FakeVideoMaker.NEWEST))
        vm.allow()
        advanceUntilIdle()

        assertFalse(vm.uiState.value.consent)
        assertEquals(listOf("waves"), maker.calls.map { it.prompt })
    }

    @Test
    fun aPickedModelStillAsksBeforeSending() = runTest {
        cloud().vault.save(GEMINI, TestCloudAccounts.KEYS.getValue(GEMINI))
        store.choose(FakeVideoMaker.FAST.name)
        val vm = newViewModel()
        vm.setPrompt("waves")
        advanceUntilIdle()

        vm.make()
        advanceUntilIdle()

        assertTrue(vm.uiState.value.consent)
        assertTrue(maker.calls.isEmpty())
        vm.refuse()
        assertFalse(vm.uiState.value.consent)
        assertTrue(maker.calls.isEmpty())
    }

    @Test
    fun returningShowsTheRunningJob() = runTest {
        cloud().connect(GEMINI)
        val gate = CompletableDeferred<CloudOutcome<com.frameflow.studio.core.ai.cloud.CloudOutput>>()
        val started = jobs().start("video", CloudJobKind.VIDEO, GEMINI) { gate.await() }
        assertIs<CloudStart.Started>(started)
        runCurrent()

        val vm = newViewModel()

        assertIs<CloudJobState.Running>(vm.uiState.first { it.job != null }.job!!.state)
        assertFalse(vm.uiState.value.canMake)
        gate.complete(CloudOutcome.Failed(CloudError.TimedOut))
    }

    @Test
    fun theResultIsSavedToMovies() = runTest {
        val vm = connected()
        vm.make()
        advanceUntilIdle()
        assertIs<CloudJobState.Done>(vm.uiState.value.job!!.state)

        vm.save()
        advanceUntilIdle()

        assertEquals(GenerateMessage.Saved, vm.messages.first())
        val saved = saver.saved.single()
        assertEquals(SavedKind.VIDEO, saved.kind)
        assertEquals("video/mp4", saved.mimeType)
        assertTrue(Regex("""FRAMEFLOW-video-\d{8}-\d{6}\.mp4""").matches(saved.displayName), saved.displayName)
        assertNull(vm.uiState.value.job)
        assertEquals(emptyList(), resultFiles())
    }

    @Test
    fun openAsProjectMakesAVideoProject() = runTest {
        val vm = connected()
        vm.make()
        advanceUntilIdle()
        val savedUri = "content://media/external/video/media/1"
        probe.assets[savedUri] = MediaAsset(id = "a1", uri = savedUri, kind = MediaKind.VIDEO, displayName = "x.mp4", width = 1280, height = 720, durationUs = 8_000_000)

        vm.openAsProject()
        advanceUntilIdle()

        val open = vm.messages.first() as GenerateMessage.OpenProject
        val document = projects.document(open.projectId)!!
        assertEquals(ProjectType.VIDEO, document.type)
        assertEquals(savedUri, document.assets.single().uri)
        assertNull(vm.uiState.value.job)
    }

    @Test
    fun cancelSaysGeminiMayStillCount() = runTest {
        val vm = connected()
        maker.gate = CompletableDeferred()
        vm.make()
        advanceUntilIdle()
        assertIs<CloudJobState.Running>(vm.uiState.value.job!!.state)

        vm.cancel()
        advanceUntilIdle()

        assertEquals(GenerateMessage.Stopped(GEMINI), vm.messages.first())
        assertNull(vm.uiState.value.job)
        assertTrue(vm.uiState.value.canMake)
    }

    @Test
    fun aFilteredVideoSaysSoAndKeepsTheWords() = runTest {
        maker.outcome = CloudOutcome.Failed(CloudError.ContentFiltered)
        val vm = connected()

        vm.make()
        advanceUntilIdle()

        assertEquals(GenerateMessage.Failed(CloudError.ContentFiltered, GEMINI), vm.messages.first())
        assertNull(vm.uiState.value.job)
        assertEquals("waves at dusk", vm.uiState.value.prompt)
    }

    @Test
    fun withoutAKeyNothingCanBeMade() = runTest {
        val vm = newViewModel()
        vm.setPrompt("waves")
        advanceUntilIdle()

        assertEquals(KeyState.NOT_SET, vm.uiState.value.key)
        assertFalse(vm.uiState.value.canMake)
        vm.make()
        vm.openModels()
        advanceUntilIdle()
        assertTrue(maker.calls.isEmpty())
        assertEquals(0, maker.modelReads)
    }

    @Test
    fun aLongPromptIsCutAt1000() = runTest {
        val vm = newViewModel()

        vm.setPrompt("a".repeat(1200))

        assertEquals(1000, vm.uiState.value.prompt.length)
    }

    @Test
    fun aReportNamesTheModelAndTheWordsTheVideoWasMadeFrom() = runTest {
        val vm = connected()
        assertNull(vm.uiState.value.report, "nothing to report before a video is made")

        vm.make()
        advanceUntilIdle()
        vm.setPrompt("a city at night")

        assertEquals(
            ReportSubject(ReportFeature.VIDEO, "Google Gemini API", FakeVideoMaker.NEWEST.displayName, "waves at dusk"),
            vm.uiState.value.report,
        )
    }

    @Test
    fun aVideoFromAPhotoIsReportedAsPhotoToVideo() = runTest {
        val vm = connected(fromPhoto = true)
        vm.choosePhoto("content://media/picker/0/photo/7")
        vm.openModels()
        advanceUntilIdle()
        vm.chooseModel(FakeVideoMaker.FAST)
        advanceUntilIdle()

        vm.make()
        advanceUntilIdle()

        assertEquals(
            ReportSubject(ReportFeature.PHOTO_TO_VIDEO, "Google Gemini API", FakeVideoMaker.FAST.displayName, "waves at dusk"),
            vm.uiState.value.report,
        )
    }

    @Test
    fun aVideoMadeBeforeTheScreenOpenedIsReportedByItsTitle() = runTest {
        val vm = connected()
        vm.make()
        advanceUntilIdle()

        val reopened = newViewModel()
        advanceUntilIdle()

        assertEquals(ReportSubject(ReportFeature.VIDEO, "Google Gemini API", "Veo", "waves at dusk"), reopened.uiState.value.report)
    }

    private companion object {
        /** 2026-12-25 10:00:00 UTC. */
        const val NOW = 1_798_192_800_000L
    }
}
