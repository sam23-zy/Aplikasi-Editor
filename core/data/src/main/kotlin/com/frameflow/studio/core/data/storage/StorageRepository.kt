package com.frameflow.studio.core.data.storage

import com.frameflow.studio.core.ai.cloud.CloudJobs
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.media.analysis.AnalysisCache
import com.frameflow.studio.core.media.audio.MusicLibrary
import com.frameflow.studio.core.media.files.MediaDirectories
import java.io.File
import javax.inject.Inject
import javax.inject.Qualifier
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

data class StorageUsage(
    val projectBytes: Long,
    val thumbnailCacheBytes: Long,
    val tempBytes: Long,
    /** What Auto Edit and Scenes measured in media, and music beat grids: made again when needed. */
    val analysisBytes: Long = 0,
    /** The built-in music rendered so far. Projects use it, so it is not cleared here. */
    val musicBytes: Long = 0,
    /** The stickers, shapes, backgrounds and frames drawn so far. Projects use them, so they are not cleared here. */
    val artBytes: Long = 0,
    /** The templates saved from projects. They are managed in Templates. */
    val templateBytes: Long = 0,
    /** Cloud results not saved or used yet; removed after 7 days. */
    val aiResultsBytes: Long = 0,
) {
    val totalBytes: Long get() = projectBytes + thumbnailCacheBytes + tempBytes + analysisBytes + musicBytes + artBytes + templateBytes + aiResultsBytes
}

/** The image cache used for media and project thumbnails. */
interface ThumbnailCache {
    fun sizeBytes(): Long

    fun clear()
}

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ProjectsDir

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class TempDir

/**
 * Space used by the app. Clearing never touches projects, the built-in music and pictures they
 * use, saved templates, a cloud result still being written, or the user's media.
 */
class StorageRepository @Inject constructor(
    @param:ProjectsDir private val projectsDir: File,
    @param:TempDir private val tempDir: File,
    private val thumbnailCache: ThumbnailCache,
    private val analysis: AnalysisCache,
    private val music: MusicLibrary,
    private val media: MediaDirectories,
    private val jobs: CloudJobs,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) {
    suspend fun usage(): StorageUsage = withContext(io) {
        StorageUsage(
            projectBytes = projectsDir.treeSize(),
            thumbnailCacheBytes = thumbnailCache.sizeBytes(),
            tempBytes = tempDir.treeSize(),
            analysisBytes = analysis.sizeBytes(),
            musicBytes = music.sizeBytes(),
            artBytes = media.art.treeSize(),
            templateBytes = media.templates.treeSize(),
            aiResultsBytes = jobs.resultsBytes(),
        )
    }

    suspend fun clearThumbnailCache() = withContext(io) { thumbnailCache.clear() }

    /** Removes every media analysis and beat grid; each is measured again when next needed. */
    suspend fun clearAnalysis() = withContext(io) { analysis.clear() }

    /** Removes the cloud results no running job is writing, and forgets the finished jobs. */
    suspend fun clearAiResults() = withContext(io) { jobs.clearResults() }

    suspend fun clearTemporaryFiles() = withContext(io) {
        tempDir.listFiles()?.forEach { it.deleteRecursively() }
        Unit
    }

    private fun File.treeSize(): Long = walkTopDown().filter { it.isFile }.sumOf { it.length() }
}
