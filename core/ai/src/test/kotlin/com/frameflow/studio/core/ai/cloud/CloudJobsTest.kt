package com.frameflow.studio.core.ai.cloud

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.frameflow.studio.core.ai.cloud.CloudJobKind.IMAGE
import com.frameflow.studio.core.ai.cloud.CloudJobKind.MUSIC
import com.frameflow.studio.core.ai.cloud.CloudJobKind.VIDEO
import com.frameflow.studio.core.ai.engine.HeardResult
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.AiProviderId.GEMINI
import com.frameflow.studio.core.model.ai.AiProviderId.STABILITY
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.CloudUse
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Jobs run in the test's background scope; a fresh CloudJobs over the same store and folder is "after a restart". */
@OptIn(ExperimentalCoroutinesApi::class)
class CloudJobsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private class MemoryJobStore : CloudJobStore {
        var records = emptyList<CloudJobRecord>()

        override suspend fun load() = records

        override suspend fun save(records: List<CloudJobRecord>) {
            this.records = records
        }
    }

    private class TestGate(var refusal: CloudError? = null) : CloudGate {
        override suspend fun refusal(provider: AiProviderId, counts: Boolean, use: CloudUse) = refusal

        override suspend fun allow(provider: AiProviderId, use: CloudUse) = Unit
    }

    private val day = 24 * 60 * 60 * 1000L
    private var now = 1_800_000_000_000L
    private var nextId = 0
    private val store = MemoryJobStore()
    private val gate = TestGate()
    private lateinit var results: CloudResults

    @Before
    fun setUp() {
        results = CloudResults(folder.newFolder("ai-results"))
    }

    private fun TestScope.newJobs() = CloudJobs(backgroundScope, CloudResults(results.dir), store, gate, IdGenerator { "job${++nextId}" }, Clock { now })

    private fun image(text: String = "x"): suspend CloudWork.() -> CloudOutcome<CloudOutput> =
        { CloudOutcome.Ok(CloudOutput.FileResult(newFile("png").apply { writeText(text) }, "image/png")) }

    @Test
    fun aJobOutlivesTheScreenThatStartedIt() = runTest {
        val jobs = newJobs()
        val screen = CoroutineScope(coroutineContext + Job())
        val release = CompletableDeferred<Unit>()
        screen.launch {
            jobs.start("image", IMAGE, STABILITY) {
                release.await()
                CloudOutcome.Ok(CloudOutput.FileResult(newFile("png").apply { writeText("x") }, "image/png"))
            }
        }
        runCurrent()
        screen.cancel()
        release.complete(Unit)
        runCurrent()

        assertTrue(jobs.jobs.value.single().state is CloudJobState.Done)
    }

    @Test
    fun theJobCarriesWhatStartedIt() = runTest {
        val jobs = newJobs()
        val release = CompletableDeferred<Unit>()
        val started = jobs.start("photo:p1", CloudJobKind.ERASE, STABILITY, projectId = "p1", baseAssetId = "a1", title = "Erase", note = "n") {
            progress(0.25f)
            release.await()
            image().invoke(this)
        }
        runCurrent()

        val job = jobs.jobs.value.single()
        assertEquals(CloudStart.Started(job.id), started)
        assertEquals(listOf("photo:p1", "p1", "a1", "Erase", "n"), listOf(job.key, job.projectId, job.baseAssetId, job.title, job.note))
        assertEquals(now, job.startedAtMillis)
        assertEquals(CloudJobState.Running(0.25f), job.state)
        assertEquals(job, jobs.job("photo:p1").first())
        assertNull(jobs.job("other").first())
        release.complete(Unit)
    }

    @Test
    fun aBlockedJobNeverRuns() = runTest {
        val jobs = newJobs()
        gate.refusal = CloudError.NeedsConsent
        var ran = false

        assertEquals(CloudStart.Blocked(CloudError.NeedsConsent), jobs.start("image", IMAGE, STABILITY) { ran = true; CloudOutcome.Failed(CloudError.NoKey) })

        runCurrent()
        assertFalse(ran)
        assertTrue(jobs.jobs.value.isEmpty())
    }

    @Test
    fun oneJobPerKeyAtATime() = runTest {
        val jobs = newJobs()
        jobs.start("music", MUSIC, STABILITY) { awaitCancellation() }

        assertEquals(CloudStart.Busy, jobs.start("music", MUSIC, STABILITY) { CloudOutcome.Failed(CloudError.NoKey) })
        assertTrue(jobs.start("other", MUSIC, STABILITY) { awaitCancellation() } is CloudStart.Started)
    }

    @Test
    fun aFailureIsKeptAndAnExceptionIsAnUnexpectedAnswer() = runTest {
        val jobs = newJobs()
        jobs.start("a", IMAGE, STABILITY) { CloudOutcome.Failed(CloudError.NoCredits) }
        jobs.start("b", IMAGE, STABILITY) { newFile("png").writeText("half"); throw IOException("disk") }
        runCurrent()

        assertEquals(listOf(CloudJobState.Failed(CloudError.NoCredits), CloudJobState.Failed(CloudError.UnexpectedAnswer)), jobs.jobs.value.map { it.state })
        assertTrue(results.dir.listFiles().orEmpty().isEmpty())
        assertTrue(store.records.isEmpty())
    }

    @Test
    fun cancelStopsWaitingAndRemovesItsFiles() = runTest {
        val jobs = newJobs()
        lateinit var file: File
        val id = (jobs.start("video", VIDEO, GEMINI) { file = newFile("mp4").apply { writeText("part") }; remember("op", "models/veo-x"); awaitCancellation() } as CloudStart.Started).id
        runCurrent()

        jobs.cancel(id)
        runCurrent()

        assertEquals(CloudJobState.Cancelled, jobs.jobs.value.single().state)
        assertFalse(file.exists())
        assertTrue(store.load().isEmpty())
    }

    @Test
    fun aFinishedFileIsRememberedAcrossARestart() = runTest {
        val jobs = newJobs()
        jobs.start("image", IMAGE, STABILITY, title = "a lighthouse", note = "n") { CloudOutcome.Ok(CloudOutput.FileResult(newFile("png").apply { writeText("x") }, "image/png")) }
        runCurrent()

        val again = newJobs()
        again.restore(emptyMap())

        val done = again.jobs.value.single()
        assertEquals("a lighthouse", done.title)
        assertEquals("n", done.note)
        val output = (done.state as CloudJobState.Done).output as CloudOutput.FileResult
        assertEquals("x", output.file.readText())
        assertEquals("image/png", output.mimeType)
    }

    @Test
    fun wordsAreNotKeptAcrossARestart() = runTest {
        val jobs = newJobs()
        jobs.start("captions:p1", CloudJobKind.CAPTIONS, AiProviderId.GROQ) { CloudOutcome.Ok(CloudOutput.Heard(HeardResult.NoSpeech)) }
        runCurrent()
        assertEquals(CloudJobState.Done(CloudOutput.Heard(HeardResult.NoSpeech)), jobs.jobs.value.single().state)

        val again = newJobs()
        again.restore(emptyMap())

        assertTrue(again.jobs.value.isEmpty())
    }

    @Test
    fun aSavedVideoOperationIsResumedAfterARestart() = runTest {
        val jobs = newJobs()
        jobs.start("video", VIDEO, GEMINI) { remember("models/veo-x/operations/1", "models/veo-x"); awaitCancellation() }
        runCurrent()

        val again = newJobs()
        var resumed: CloudJobRecord? = null
        gate.refusal = CloudError.LimitReached(1)
        again.restore(
            mapOf(
                VIDEO to CloudResumer { work, record ->
                    resumed = record
                    CloudOutcome.Ok(CloudOutput.FileResult(work.newFile("mp4").apply { writeText("v") }, "video/mp4"))
                },
            ),
        )
        runCurrent()

        assertEquals("models/veo-x/operations/1", resumed!!.operation)
        assertEquals("models/veo-x", resumed!!.model)
        val job = again.jobs.value.single()
        assertEquals(jobs.jobs.value.single().id, job.id)
        assertTrue(job.state is CloudJobState.Done)
        assertEquals(1, store.records.size)
        assertEquals("video/mp4", store.records.single().mimeType)
    }

    @Test
    fun anOperationWithNoResumerIsDropped() = runTest {
        val jobs = newJobs()
        jobs.start("video", VIDEO, GEMINI) { remember("op", "models/veo-x"); awaitCancellation() }
        runCurrent()

        val again = newJobs()
        again.restore(emptyMap())

        assertTrue(again.jobs.value.isEmpty())
        assertTrue(store.records.isEmpty())
    }

    @Test
    fun aRecordWhoseFileIsGoneIsDropped() = runTest {
        val jobs = newJobs()
        jobs.start("image", IMAGE, STABILITY, work = image())
        runCurrent()
        results.dir.listFiles()!!.forEach { it.delete() }

        val again = newJobs()
        again.restore(emptyMap())

        assertTrue(again.jobs.value.isEmpty())
        assertTrue(store.records.isEmpty())
    }

    @Test
    fun resultsOlderThanSevenDaysAreRemoved() = runTest {
        val jobs = newJobs()
        val old = File(results.dir, "old.png").apply { writeText("o"); setLastModified(now - 8 * day) }
        val recent = File(results.dir, "new.png").apply { writeText("n"); setLastModified(now - 6 * day) }
        store.records = listOf(
            CloudJobRecord("j1", "image", IMAGE, STABILITY, startedAtMillis = now - 8 * day, fileName = "old.png", mimeType = "image/png"),
            CloudJobRecord("j2", "image2", IMAGE, STABILITY, startedAtMillis = now - 6 * day, fileName = "new.png", mimeType = "image/png"),
            CloudJobRecord("j3", "video", VIDEO, GEMINI, startedAtMillis = now - 8 * day, operation = "op", model = "m"),
        )

        jobs.sweep()

        assertFalse(old.exists())
        assertTrue(recent.exists())
        assertEquals(listOf("j2"), store.records.map { it.id })
    }

    @Test
    fun clearKeepsARunningJobsFile() = runTest {
        val jobs = newJobs()
        lateinit var running: File
        jobs.start("video", VIDEO, GEMINI) { running = newFile("mp4").apply { writeText("r") }; awaitCancellation() }
        jobs.start("image", IMAGE, STABILITY, work = image("i"))
        runCurrent()
        File(results.dir, "stray.png").writeText("s")

        jobs.clearResults()

        assertTrue(running.exists())
        assertEquals(listOf(running), results.dir.listFiles()!!.toList())
        assertEquals(listOf(VIDEO), jobs.jobs.value.map { it.kind })
        assertTrue(store.records.isEmpty())
        assertEquals(1L, jobs.resultsBytes())
    }

    @Test
    fun startingAgainReplacesTheOldResult() = runTest {
        val jobs = newJobs()
        lateinit var first: File
        jobs.start("image", IMAGE, STABILITY) { first = newFile("png").apply { writeText("1") }; CloudOutcome.Ok(CloudOutput.FileResult(first, "image/png")) }
        runCurrent()

        jobs.start("image", IMAGE, STABILITY) { awaitCancellation() }
        runCurrent()

        assertFalse(first.exists())
        assertEquals(1, jobs.jobs.value.size)
        assertTrue(store.records.isEmpty())
    }

    @Test
    fun dismissDeletesTheFileUnlessKept() = runTest {
        val jobs = newJobs()
        jobs.start("a", IMAGE, STABILITY, work = image("a"))
        jobs.start("b", IMAGE, STABILITY, work = image("b"))
        runCurrent()
        val (a, b) = jobs.jobs.value
        val fileA = ((a.state as CloudJobState.Done).output as CloudOutput.FileResult).file
        val fileB = ((b.state as CloudJobState.Done).output as CloudOutput.FileResult).file

        jobs.dismiss(a.id)
        jobs.dismiss(b.id, keepFile = true)

        assertFalse(fileA.exists())
        assertTrue(fileB.exists())
        assertTrue(jobs.jobs.value.isEmpty())
        assertTrue(store.records.isEmpty())
    }

    @Test
    fun theStoreKeepsRecordsAsJson() = runTest {
        val prefs = PreferenceDataStoreFactory.create(scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + Job())) { File(folder.root, "ai_cloud.preferences_pb") }
        val saved = DataStoreCloudJobStore(prefs)
        val record = CloudJobRecord("j1", "video", VIDEO, GEMINI, projectId = "p", title = "waves", startedAtMillis = 5, operation = "op", model = "m")

        saved.save(listOf(record))
        assertEquals(listOf(record), DataStoreCloudJobStore(prefs).load())

        prefs.edit { it[stringPreferencesKey("jobs")] = "not json" }
        assertTrue(saved.load().isEmpty())
    }

    @Test
    fun aRunningJobIsNotDismissed() = runTest {
        val jobs = newJobs()
        val id = (jobs.start("a", IMAGE, STABILITY) { awaitCancellation() } as CloudStart.Started).id
        runCurrent()

        jobs.dismiss(id)

        assertTrue(jobs.jobs.value.single().state is CloudJobState.Running)
    }
}
