package com.frameflow.studio.core.data.storage

import com.frameflow.studio.core.common.IoDispatcher
import java.io.File
import javax.inject.Inject
import javax.inject.Qualifier
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

data class StorageUsage(
    val projectBytes: Long,
    val thumbnailCacheBytes: Long,
    val tempBytes: Long,
) {
    val totalBytes: Long get() = projectBytes + thumbnailCacheBytes + tempBytes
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

/** Space used by the app. Clearing never touches projects or the user's media. */
class StorageRepository @Inject constructor(
    @param:ProjectsDir private val projectsDir: File,
    @param:TempDir private val tempDir: File,
    private val thumbnailCache: ThumbnailCache,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) {
    suspend fun usage(): StorageUsage = withContext(io) {
        StorageUsage(
            projectBytes = projectsDir.treeSize(),
            thumbnailCacheBytes = thumbnailCache.sizeBytes(),
            tempBytes = tempDir.treeSize(),
        )
    }

    suspend fun clearThumbnailCache() = withContext(io) { thumbnailCache.clear() }

    suspend fun clearTemporaryFiles() = withContext(io) {
        tempDir.listFiles()?.forEach { it.deleteRecursively() }
        Unit
    }

    private fun File.treeSize(): Long = walkTopDown().filter { it.isFile }.sumOf { it.length() }
}
