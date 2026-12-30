package com.frameflow.studio

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.autoedit.AutoEditCache
import com.frameflow.studio.core.ai.cloud.CloudJobKind
import com.frameflow.studio.core.ai.cloud.CloudJobRecord
import com.frameflow.studio.core.ai.cloud.CloudJobState
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.data.storage.StorageRepository
import com.frameflow.studio.core.data.storage.ThumbnailCache
import com.frameflow.studio.core.media.analysis.AnalysisCache
import com.frameflow.studio.core.media.files.MediaDirectories
import com.frameflow.studio.core.media.files.cacheFolder
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.testing.FakeCloudJobStore
import com.frameflow.studio.core.testing.FakeMusicLibrary
import com.frameflow.studio.core.testing.FakeProjectRepository
import com.frameflow.studio.core.testing.FakeVideoMaker
import com.frameflow.studio.core.testing.testCloudJobs
import java.io.File
import java.io.IOException
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class StartupTasksTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val day = 24L * 60 * 60 * 1_000
    private val repository = FakeProjectRepository(now = 100 * day)

    @Test
    fun startupEmptiesExpiredTrashAndTemporaryFiles() = runTest {
        repository.put(document("expired"), deletedAt = 69 * day)
        repository.put(document("recent"), deletedAt = 99 * day)
        repository.put(document("active"))
        val temp = tempFolderWithLeftovers()

        startup(temp).run().join()

        assertEquals(setOf("recent", "active"), repository.entries.value.keys)
        assertEquals(0, temp.listFiles()!!.size)
    }

    @Test
    fun startupRebuildsTheIndexFirst() = runTest {
        startup(tmpFolder()).run().join()

        assertEquals(listOf("rebuildIndex", "purgeTrash", "sweepMedia"), repository.housekeeping)
    }

    @Test
    fun startupSweepsProjectMediaAfterPurgingTrash() = runTest {
        startup(tmpFolder()).run().join()

        val calls = repository.housekeeping
        assertTrue("calls were $calls", calls.indexOf("purgeTrash") in 0 until calls.indexOf("sweepMedia"))
    }

    @Test
    fun aFailedStepDoesNotStopTheNextOne() = runTest {
        repository.purgeFailure = IOException("disk unavailable")
        val temp = tempFolderWithLeftovers()

        startup(temp).run().join()

        assertEquals(1, repository.purgeCalls)
        assertEquals(0, temp.listFiles()!!.size)
    }

    @Test
    fun startupSweepsOldCloudResultsAndBringsBackSavedOnes() = runTest {
        val now = 1_800_000_000_000L
        val aiResults = tmp.newFolder("ai-results")
        val old = File(aiResults, "job0-1.png").apply { writeText("o"); setLastModified(now - 8 * day) }
        File(aiResults, "job1-1.png").apply { writeText("n"); setLastModified(now - day) }
        jobStore.records = listOf(
            CloudJobRecord("job0", "image0", CloudJobKind.IMAGE, AiProviderId.STABILITY, startedAtMillis = now - 8 * day, fileName = "job0-1.png", mimeType = "image/png"),
            CloudJobRecord("job1", "image1", CloudJobKind.IMAGE, AiProviderId.STABILITY, title = "a lighthouse", startedAtMillis = now - day, fileName = "job1-1.png", mimeType = "image/png"),
        )

        val startup = startup(tmpFolder(), aiResults)
        startup.run().join()

        assertFalse(old.exists())
        val kept = jobs.jobs.value.single()
        assertEquals("a lighthouse", kept.title)
        assertTrue(kept.state is CloudJobState.Done)
    }

    @Test
    fun aSavedVideoJobIsCheckedAgainAtStart() = runTest {
        val now = 1_800_000_000_000L
        val aiResults = tmp.newFolder("ai-results")
        jobStore.records = listOf(
            CloudJobRecord(
                "job7", "video", CloudJobKind.VIDEO, AiProviderId.GEMINI, title = "waves at dusk",
                startedAtMillis = now - 60_000, operation = "models/veo-x/operations/7", model = "models/veo-x",
            ),
        )

        startup(tmpFolder(), aiResults).run().join()

        assertEquals(listOf("models/veo-x/operations/7"), videoMaker.resumed)
        val job = jobs.jobs.value.single()
        assertEquals("waves at dusk", job.title)
        assertTrue(job.state is CloudJobState.Done)
        val file = aiResults.list()!!.single()
        assertTrue(file, file.startsWith("job7-") && file.endsWith(".mp4"))
    }

    @Test
    fun sweepsAutoEditFilesAfterTheTemporaryFiles() = runTest {
        val now = 1_800_000_000_000L
        val lastStart = AutoEditCache(context, Clock { now - 2 * day })
        val oldAnswer = lastStart.saveAnswer("an answer from two days ago")
        val leftover = lastStart.newRun().apply { resolve("c1.aac").writeText("sound") }
        val temp = tempFolderWithLeftovers()
        // Clearing the temporary files waits on a dispatcher of its own, so what comes after it can be watched.
        val storageIo = HeldDispatcher()

        val run = startup(temp, storageIo = storageIo, autoEditCache = AutoEditCache(context, Clock { now })).run()
        runCurrent()

        assertTrue("Auto Edit was swept before the temporary files were cleared", leftover.isDirectory)
        assertTrue(temp.list()!!.isNotEmpty())
        storageIo.release()
        run.join()

        assertEquals(0, temp.list()!!.size)
        assertFalse(leftover.exists())
        assertNull(AutoEditCache(context, Clock { now }).readAnswer(oldAnswer))
    }

    @After
    fun clearAutoEditFiles() {
        File(context.cacheFolder(), "auto-edit").deleteRecursively()
    }

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val media: MediaDirectories by lazy { tmp.newFolder("media").let { MediaDirectories(it, it, it, it, File(it, "analysis"), it, it, it, it) } }
    private val jobStore = FakeCloudJobStore()
    private val videoMaker = FakeVideoMaker()
    private lateinit var jobs: com.frameflow.studio.core.ai.cloud.CloudJobs

    private fun tmpFolder(): File = tmp.newFolder("tmp")

    private fun TestScope.startup(
        temp: File,
        aiResults: File = tmp.newFolder("ai"),
        storageIo: CoroutineDispatcher = UnconfinedTestDispatcher(testScheduler),
        autoEditCache: AutoEditCache = AutoEditCache(context, Clock { 1_800_000_000_000L }),
    ): StartupTasks {
        jobs = testCloudJobs(backgroundScope, aiResults, store = jobStore, clock = { 1_800_000_000_000L })
        return StartupTasks(
            projects = repository,
            storage = StorageRepository(
                tmp.newFolder("projects"),
                temp,
                NoCache,
                AnalysisCache(media),
                FakeMusicLibrary(),
                media,
                jobs,
                storageIo,
            ),
            autoEditCache = autoEditCache,
            jobs = jobs,
            videoMaker = videoMaker,
            scope = backgroundScope,
        )
    }

    private fun tempFolderWithLeftovers(): File = tmp.newFolder("tmp").apply {
        resolve("export.part").writeText("unfinished")
        resolve("frames").mkdirs()
    }

    private fun document(id: String) = ProjectDocument(
        id = id,
        name = id,
        type = ProjectType.VIDEO,
        canvas = Canvas(AspectRatio.Portrait9x16, ResolutionPreset.P1080, frameRate = 30),
        createdAtMillis = 0,
        updatedAtMillis = 0,
    )

    /** Holds what is sent to it until [release] runs it, here and in order. */
    private class HeldDispatcher : CoroutineDispatcher() {
        private val held = ArrayDeque<Runnable>()

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            held.addLast(block)
        }

        fun release() {
            while (held.isNotEmpty()) held.removeFirst().run()
        }
    }

    private object NoCache : ThumbnailCache {
        override fun sizeBytes(): Long = 0

        override fun clear() = Unit
    }
}
