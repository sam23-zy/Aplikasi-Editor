package com.frameflow.studio.feature.aistudio.generate

import com.frameflow.studio.core.ai.cloud.CloudJobKind
import com.frameflow.studio.core.ai.cloud.CloudJobState
import com.frameflow.studio.core.ai.cloud.CloudJobs
import com.frameflow.studio.core.ai.cloud.CloudOutcome
import com.frameflow.studio.core.ai.cloud.CloudOutput
import com.frameflow.studio.core.ai.cloud.CloudStart
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.data.importing.ImportMediaUseCase
import com.frameflow.studio.core.media.export.SavedKind
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ai.AiProviderId.STABILITY
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.ImageAspect
import com.frameflow.studio.core.model.ai.ImageStyle
import com.frameflow.studio.core.model.ai.KeyState
import com.frameflow.studio.core.testing.FakeImageMaker
import com.frameflow.studio.core.testing.FakeMediaProbe
import com.frameflow.studio.core.testing.FakeProjectRepository
import com.frameflow.studio.core.testing.FakeSettingsRepository
import com.frameflow.studio.core.testing.FakeThumbnailGenerator
import com.frameflow.studio.core.testing.ImageCall
import com.frameflow.studio.core.testing.MainDispatcherRule
import com.frameflow.studio.core.testing.TestCloudAccounts
import com.frameflow.studio.core.testing.testCloudJobs
import com.frameflow.studio.core.ui.report.ReportFeature
import com.frameflow.studio.core.ui.report.ReportSubject
import java.io.File
import java.time.ZoneOffset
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
class ImageViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val tmp = TemporaryFolder()

    private val maker = FakeImageMaker()
    private val saver = FakeResultSaver()
    private val probe = FakeMediaProbe()
    private val projects = FakeProjectRepository()
    private var nextId = 0
    private val clock = Clock { NOW }
    private val importer = ImportMediaUseCase(probe, FakeThumbnailGenerator(), projects, FakeSettingsRepository(), IdGenerator { "id${++nextId}" }, clock)
    private var cloud: TestCloudAccounts? = null
    private var jobs: CloudJobs? = null

    private fun TestScope.eager() = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + Job(backgroundScope.coroutineContext.job))

    private fun TestScope.cloud(): TestCloudAccounts = cloud ?: TestCloudAccounts(eager(), tmp.newFolder("cloud")).also { cloud = it }

    private fun TestScope.jobs(): CloudJobs = jobs ?: testCloudJobs(eager(), resultsDir, gate = cloud().accounts).also { jobs = it }

    private val resultsDir get() = File(tmp.root, "ai-results")

    private fun TestScope.newViewModel() = ImageViewModel(jobs(), maker, cloud().vault, cloud().accounts, saver, importer, clock, eager())

    /** A view model with the Stability key saved and sending allowed. */
    private suspend fun TestScope.connected(): ImageViewModel {
        cloud().connect(STABILITY)
        return newViewModel()
    }

    private fun resultFiles(): List<String> = resultsDir.list().orEmpty().toList()

    @Test
    fun makingAsksBeforeSending() = runTest {
        cloud().vault.save(STABILITY, TestCloudAccounts.KEYS.getValue(STABILITY))
        val vm = newViewModel()
        vm.setPrompt("a lighthouse")
        advanceUntilIdle()

        vm.make()
        advanceUntilIdle()

        assertTrue(vm.uiState.value.consent)
        assertTrue(maker.calls.isEmpty())

        vm.allow()
        advanceUntilIdle()

        assertFalse(vm.uiState.value.consent)
        assertEquals(listOf("a lighthouse"), maker.calls.map { it.prompt })
    }

    @Test
    fun refusingSendsNothing() = runTest {
        cloud().vault.save(STABILITY, TestCloudAccounts.KEYS.getValue(STABILITY))
        val vm = newViewModel()
        vm.setPrompt("a lighthouse")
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
    fun whatWasChosenIsSentAndTheJobIsTitledWithThePrompt() = runTest {
        val vm = connected()
        vm.setPrompt("  a lighthouse on a cliff at dawn, painted in thick oils  ")
        vm.setAspect(ImageAspect.PORTRAIT)
        vm.setNegative("   ")
        vm.setStyle(ImageStyle.FANTASY_ART)
        advanceUntilIdle()

        vm.make()
        advanceUntilIdle()

        assertEquals(
            listOf(ImageCall("a lighthouse on a cliff at dawn, painted in thick oils", ImageAspect.PORTRAIT, null, ImageStyle.FANTASY_ART)),
            maker.calls,
        )
        val job = vm.uiState.value.job!!
        assertEquals("a lighthouse on a cliff at dawn, painted", job.title)
        assertEquals(CloudJobKind.IMAGE, job.kind)
        assertEquals(STABILITY, job.provider)
    }

    @Test
    fun theResultIsSavedToPictures() = runTest {
        val vm = connected()
        vm.setPrompt("a lighthouse")
        advanceUntilIdle()
        vm.make()
        advanceUntilIdle()
        assertIs<CloudJobState.Done>(vm.uiState.value.job!!.state)

        vm.save()
        advanceUntilIdle()

        assertEquals(GenerateMessage.Saved, vm.messages.first())
        assertNull(vm.uiState.value.job)
        val saved = saver.saved.single()
        assertEquals(SavedKind.PHOTO, saved.kind)
        assertEquals("image/png", saved.mimeType)
        assertTrue(Regex("""FRAMEFLOW-image-\d{8}-\d{6}\.png""").matches(saved.displayName), saved.displayName)
        assertEquals(emptyList(), resultFiles(), "the copy in the results folder goes once it is saved")
    }

    @Test
    fun aSaveThatFailsKeepsTheResult() = runTest {
        val vm = connected()
        vm.setPrompt("a lighthouse")
        advanceUntilIdle()
        vm.make()
        advanceUntilIdle()
        saver.fails = true

        vm.save()
        advanceUntilIdle()

        assertEquals(GenerateMessage.SaveFailed, vm.messages.first())
        assertIs<CloudJobState.Done>(vm.uiState.value.job!!.state)
        assertFalse(vm.uiState.value.saving)
        assertEquals(1, resultFiles().size)
    }

    @Test
    fun openAsProjectSavesThenMakesAPhotoProject() = runTest {
        val vm = connected()
        vm.setPrompt("a lighthouse")
        advanceUntilIdle()
        vm.make()
        advanceUntilIdle()
        val savedUri = "content://media/external/photo/media/1"
        probe.assets[savedUri] = MediaAsset(id = "a1", uri = savedUri, kind = MediaKind.IMAGE, displayName = "x.png", width = 64, height = 64)

        vm.openAsProject()
        advanceUntilIdle()

        val open = vm.messages.first() as GenerateMessage.OpenProject
        val document = projects.document(open.projectId)!!
        assertEquals(ProjectType.PHOTO, document.type)
        assertEquals(savedUri, document.assets.single().uri)
        assertEquals(1, saver.saved.size)
        assertNull(vm.uiState.value.job)
        assertEquals(emptyList(), resultFiles())
    }

    @Test
    fun discardRemovesTheFile() = runTest {
        val vm = connected()
        vm.setPrompt("a lighthouse")
        advanceUntilIdle()
        vm.make()
        advanceUntilIdle()
        assertEquals(1, resultFiles().size)

        vm.discard()
        advanceUntilIdle()

        assertNull(vm.uiState.value.job)
        assertEquals(emptyList(), resultFiles())
        assertTrue(saver.saved.isEmpty())
    }

    @Test
    fun aResultWaitsToBeSavedOrDiscardedBeforeAnother() = runTest {
        val vm = connected()
        vm.setPrompt("a lighthouse")
        advanceUntilIdle()
        vm.make()
        advanceUntilIdle()

        assertFalse(vm.uiState.value.canMake)
        vm.make()
        advanceUntilIdle()

        assertEquals(1, maker.calls.size)
        assertEquals(1, resultFiles().size, "the picture not saved yet is still there")
    }

    @Test
    fun aFilteredPromptSaysSo() = runTest {
        val vm = connected()
        maker.outcome = CloudOutcome.Failed(CloudError.ContentFiltered)
        vm.setPrompt("x")
        advanceUntilIdle()

        vm.make()
        advanceUntilIdle()

        assertEquals(GenerateMessage.Failed(CloudError.ContentFiltered, STABILITY), vm.messages.first())
        assertNull(vm.uiState.value.job)
        assertTrue(jobs().jobs.value.isEmpty(), "said once, then let go")
        assertEquals("x", vm.uiState.value.prompt, "the prompt stays, to change and try again")
    }

    @Test
    fun cancelStopsWaitingAndSaysSo() = runTest {
        val vm = connected()
        maker.gate = CompletableDeferred()
        vm.setPrompt("a lighthouse")
        advanceUntilIdle()
        vm.make()
        advanceUntilIdle()
        assertIs<CloudJobState.Running>(vm.uiState.value.job!!.state)
        assertFalse(vm.uiState.value.canMake)

        vm.cancel()
        advanceUntilIdle()

        assertEquals(GenerateMessage.Stopped(STABILITY), vm.messages.first())
        assertNull(vm.uiState.value.job)
        assertTrue(vm.uiState.value.canMake)
    }

    @Test
    fun returningShowsTheLatestResult() = runTest {
        cloud().connect(STABILITY)
        val started = jobs().start("image", CloudJobKind.IMAGE, STABILITY) {
            CloudOutcome.Ok(CloudOutput.FileResult(newFile("png").apply { writeText("x") }, "image/png"))
        }
        assertIs<CloudStart.Started>(started)
        runCurrent()

        assertIs<CloudJobState.Done>(newViewModel().uiState.first { it.job != null }.job!!.state)
    }

    @Test
    fun aLongPromptIsCutAt1000() = runTest {
        val vm = newViewModel()

        vm.setPrompt("a".repeat(1200))
        vm.setNegative("b".repeat(1200))

        assertEquals(1000, vm.uiState.value.prompt.length)
        assertEquals(1000, vm.uiState.value.negative.length)
    }

    @Test
    fun withoutAKeyNothingCanBeMade() = runTest {
        cloud().connect(STABILITY)
        cloud().vault.remove(STABILITY)
        val vm = newViewModel()
        vm.setPrompt("x")
        advanceUntilIdle()

        assertEquals(KeyState.NOT_SET, vm.uiState.value.key)
        assertFalse(vm.uiState.value.canMake)
        vm.make()
        advanceUntilIdle()
        assertTrue(maker.calls.isEmpty())
    }

    @Test
    fun aBlankPromptCannotBeMade() = runTest {
        val vm = connected()
        vm.setPrompt("   ")
        advanceUntilIdle()

        assertFalse(vm.uiState.value.canMake)
    }

    @Test
    fun savedNamesSayWhatAndWhen() {
        assertEquals("FRAMEFLOW-image-20261225-100000.png", GeneratedNames.of("image", "png", NOW, ZoneOffset.UTC))
        assertEquals("FRAMEFLOW-music-20261225-180000.mp3", GeneratedNames.of("music", "mp3", NOW, ZoneOffset.ofHours(8)))
    }

    @Test
    fun aTitleIsTheFirst40CharactersWithNoSpaceLeftAtTheEnd() {
        assertEquals("a lighthouse", GeneratedNames.title("a lighthouse"))
        assertEquals("slow lo-fi beat with warm vinyl crackle", GeneratedNames.title("slow lo-fi beat with warm vinyl crackle and soft keys"))
        assertEquals("a".repeat(40), GeneratedNames.title("a".repeat(50)))
    }

    @Test
    fun aReportNamesTheWordsThePictureWasMadeFrom() = runTest {
        val vm = connected()
        vm.setPrompt("a lighthouse at dawn")
        advanceUntilIdle()
        assertNull(vm.uiState.value.report, "nothing to report before a picture is made")

        vm.make()
        advanceUntilIdle()
        vm.setPrompt("a forest")

        assertEquals(ReportSubject(ReportFeature.IMAGE, "Stability AI", "Stable Image Core", "a lighthouse at dawn"), vm.uiState.value.report)
    }

    private companion object {
        /** 2026-12-25 10:00:00 UTC. */
        const val NOW = 1_798_192_800_000L
    }
}
