package com.frameflow.studio.core.data.storage

import java.io.File
import kotlin.test.assertEquals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class StorageRepositoryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private class FakeThumbnailCache(var bytes: Long) : ThumbnailCache {
        override fun sizeBytes() = bytes
        override fun clear() {
            bytes = 0
        }
    }

    private fun File.withFile(name: String, size: Int) = File(this, name).also {
        it.parentFile!!.mkdirs()
        it.writeBytes(ByteArray(size))
    }

    @Test
    fun usage_addsUpProjectsCacheAndTemporaryFiles() = runTest {
        val projects = tmp.newFolder("projects").apply { withFile("a/project.json", 300); withFile("b/project.json", 200) }
        val temp = tmp.newFolder("tmp").apply { withFile("export.mp4", 1_000) }
        val repository = StorageRepository(projects, temp, FakeThumbnailCache(4_000), UnconfinedTestDispatcher(testScheduler))

        assertEquals(StorageUsage(projectBytes = 500, thumbnailCacheBytes = 4_000, tempBytes = 1_000), repository.usage())
        assertEquals(5_500L, repository.usage().totalBytes)
    }

    @Test
    fun clearing_emptiesCacheAndTemporaryFiles_butNeverProjects() = runTest {
        val projects = tmp.newFolder("projects").apply { withFile("a/project.json", 300) }
        val temp = tmp.newFolder("tmp").apply { withFile("x/part.bin", 1_000) }
        val repository = StorageRepository(projects, temp, FakeThumbnailCache(4_000), UnconfinedTestDispatcher(testScheduler))

        repository.clearThumbnailCache()
        repository.clearTemporaryFiles()

        assertEquals(StorageUsage(projectBytes = 300, thumbnailCacheBytes = 0, tempBytes = 0), repository.usage())
        assertEquals(true, temp.isDirectory)
    }
}
