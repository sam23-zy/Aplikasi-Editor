package com.frameflow.studio

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.data.storage.StorageRepository
import com.frameflow.studio.core.data.storage.ThumbnailCache
import com.frameflow.studio.core.media.analysis.AnalysisCache
import com.frameflow.studio.core.media.files.MediaDirectories
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.testing.FakeMusicLibrary
import com.frameflow.studio.core.testing.FakeProjectRepository
import java.io.File
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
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
    fun aFailedStepDoesNotStopTheNextOne() = runTest {
        repository.purgeFailure = IOException("disk unavailable")
        val temp = tempFolderWithLeftovers()

        startup(temp).run().join()

        assertEquals(1, repository.purgeCalls)
        assertEquals(0, temp.listFiles()!!.size)
    }

    private val media: MediaDirectories by lazy { tmp.newFolder("media").let { MediaDirectories(it, it, it, it, File(it, "analysis"), it, it, it, it) } }

    private fun TestScope.startup(temp: File) = StartupTasks(
        projects = repository,
        storage = StorageRepository(
            tmp.newFolder("projects"),
            temp,
            NoCache,
            AnalysisCache(media),
            FakeMusicLibrary(),
            media,
            UnconfinedTestDispatcher(testScheduler),
        ),
        scope = backgroundScope,
    )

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

    private object NoCache : ThumbnailCache {
        override fun sizeBytes(): Long = 0

        override fun clear() = Unit
    }
}
