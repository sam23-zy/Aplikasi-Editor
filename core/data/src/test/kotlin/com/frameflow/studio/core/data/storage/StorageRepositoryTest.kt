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

    private val media: MediaDirectories by lazy {
        val others = tmp.newFolder("other")
        MediaDirectories(others, others, others, others, tmp.newFolder("analysis"), others, tmp.newFolder("assets"), tmp.newFolder("templates"), others)
    }

    private fun analysis(): Pair<File, AnalysisCache> = media.analysis to AnalysisCache(media)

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
        val repository = StorageRepository(projects, temp, FakeThumbnailCache(4_000), analysis, FakeMusic(9_000), media, UnconfinedTestDispatcher(testScheduler))

        assertEquals(
            StorageUsage(projectBytes = 500, thumbnailCacheBytes = 4_000, tempBytes = 1_000, analysisBytes = 750, musicBytes = 9_000),
            repository.usage(),
        )
        assertEquals(15_250L, repository.usage().totalBytes)
    }

    @Test
    fun usage_measuresStickersAndSavedTemplates() = runTest {
        val (_, analysis) = analysis()
        media.art.withFile("sticker-heart-v1.png", 2_000)
        media.art.withFile("bg-snow-1080x1920-v1.png", 500)
        media.templates.withFile("t1.json", 120)
        val repository = StorageRepository(tmp.newFolder("projects"), tmp.newFolder("tmp"), FakeThumbnailCache(0), analysis, FakeMusic(0), media, UnconfinedTestDispatcher(testScheduler))

        val usage = repository.usage()

        assertEquals(2_500L, usage.artBytes)
        assertEquals(120L, usage.templateBytes)
        assertEquals(2_620L, usage.totalBytes)
        // Stickers are drawn again when needed, but projects use them: nothing here clears them.
        repository.clearAnalysis()
        repository.clearTemporaryFiles()
        repository.clearThumbnailCache()
        assertEquals(usage, repository.usage())
    }

    @Test
    fun clearing_emptiesCacheAndTemporaryFiles_butNeverProjects() = runTest {
        val projects = tmp.newFolder("projects").apply { withFile("a/project.json", 300) }
        val temp = tmp.newFolder("tmp").apply { withFile("x/part.bin", 1_000) }
        val (analysisDir, analysis) = analysis()
        analysisDir.withFile("k1.json", 600)
        val repository = StorageRepository(projects, temp, FakeThumbnailCache(4_000), analysis, FakeMusic(9_000), media, UnconfinedTestDispatcher(testScheduler))

        repository.clearThumbnailCache()
        repository.clearTemporaryFiles()
        repository.clearAnalysis()

        // The built-in music stays: projects use it.
        assertEquals(StorageUsage(projectBytes = 300, thumbnailCacheBytes = 0, tempBytes = 0, analysisBytes = 0, musicBytes = 9_000), repository.usage())
        assertEquals(true, temp.isDirectory)
    }
}
