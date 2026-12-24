package com.frameflow.studio.core.data.storage

import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.media.analysis.AnalysisCache
import com.frameflow.studio.core.media.audio.MusicLibrary
import com.frameflow.studio.core.media.files.MediaDirectories
import java.io.File
import java.io.IOException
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

    /** Built-in music that is only measured here. */
    private class FakeMusic(val bytes: Long) : MusicLibrary {
        override fun isReady(track: MusicTrack) = false
        override suspend fun ensure(track: MusicTrack): File = throw IOException("not here")
        override fun sizeBytes() = bytes
    }

    private fun analysis(): Pair<File, AnalysisCache> {
        val dir = tmp.newFolder("analysis")
        val others = tmp.newFolder("other")
        return dir to AnalysisCache(MediaDirectories(others, others, others, others, dir, others, others, others, others))
    }

    private fun File.withFile(name: String, size: Int) = File(this, name).also {
        it.parentFile!!.mkdirs()
        it.writeBytes(ByteArray(size))
    }

    @Test
    fun usage_addsUpProjectsCacheAndTemporaryFiles() = runTest {
        val projects = tmp.newFolder("projects").apply { withFile("a/project.json", 300); withFile("b/project.json", 200) }
        val temp = tmp.newFolder("tmp").apply { withFile("export.mp4", 1_000) }
        val (analysisDir, analysis) = analysis()
        analysisDir.withFile("k1.json", 600)
        analysisDir.withFile("beats-k2.json", 150)
        val repository = StorageRepository(projects, temp, FakeThumbnailCache(4_000), analysis, FakeMusic(9_000), UnconfinedTestDispatcher(testScheduler))

        assertEquals(
            StorageUsage(projectBytes = 500, thumbnailCacheBytes = 4_000, tempBytes = 1_000, analysisBytes = 750, musicBytes = 9_000),
            repository.usage(),
        )
        assertEquals(15_250L, repository.usage().totalBytes)
    }

    @Test
    fun clearing_emptiesCacheAndTemporaryFiles_butNeverProjects() = runTest {
        val projects = tmp.newFolder("projects").apply { withFile("a/project.json", 300) }
        val temp = tmp.newFolder("tmp").apply { withFile("x/part.bin", 1_000) }
        val (analysisDir, analysis) = analysis()
        analysisDir.withFile("k1.json", 600)
        val repository = StorageRepository(projects, temp, FakeThumbnailCache(4_000), analysis, FakeMusic(9_000), UnconfinedTestDispatcher(testScheduler))

        repository.clearThumbnailCache()
        repository.clearTemporaryFiles()
        repository.clearAnalysis()

        // The built-in music stays: projects use it.
        assertEquals(StorageUsage(projectBytes = 300, thumbnailCacheBytes = 0, tempBytes = 0, analysisBytes = 0, musicBytes = 9_000), repository.usage())
        assertEquals(true, temp.isDirectory)
    }
}
