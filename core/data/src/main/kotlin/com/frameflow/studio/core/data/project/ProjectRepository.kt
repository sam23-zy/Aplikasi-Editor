package com.frameflow.studio.core.data.project

import com.frameflow.studio.core.model.AppSettings
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectSummary
import com.frameflow.studio.core.model.ProjectType
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow

/** Projects stay in the trash this long before they are deleted for good. */
const val TRASH_RETENTION_MILLIS: Long = 30L * 24 * 60 * 60 * 1_000

/**
 * A project's media file no version of it names is swept only once it is this old, so a file a
 * flow has written but not yet put in the document is never taken from under it.
 */
const val MEDIA_SWEEP_MIN_AGE_MILLIS: Long = 60L * 60 * 1_000

interface ProjectRepository {
    /** Projects not in the trash, most recently edited first. */
    fun observeProjects(): Flow<List<ProjectSummary>>

    /** Projects in the trash, most recently deleted first. */
    fun observeTrash(): Flow<List<ProjectSummary>>

    fun observeSummary(id: String): Flow<ProjectSummary?>

    /**
     * Creates a project from [assets] (references only; files are never copied)
     * and returns its id. [name] defaults to the creation date and time.
     */
    suspend fun createProject(
        type: ProjectType,
        assets: List<MediaAsset>,
        settings: AppSettings,
        name: String? = null,
    ): String

    /**
     * Saves a whole [document] made elsewhere, such as by Auto Edit, as a new project and returns
     * its id. The project gets a new id and is created and updated now; everything else, its
     * track, clip and text ids included, is kept.
     */
    suspend fun createProject(document: ProjectDocument): String

    suspend fun rename(id: String, name: String)

    /** Copies a project (not its history) and returns the new id. */
    suspend fun duplicate(id: String): String

    suspend fun moveToTrash(id: String)

    suspend fun restoreFromTrash(id: String)

    suspend fun deletePermanently(id: String)

    suspend fun emptyTrash()

    /** Deletes trashed projects older than [olderThanMillis]; returns how many. */
    suspend fun purgeTrash(olderThanMillis: Long = TRASH_RETENTION_MILLIS): Int

    /**
     * Deletes every project's own media files, such as recordings, that no saved version of the
     * project names and that were last written over [MEDIA_SWEEP_MIN_AGE_MILLIS] ago. Projects
     * open in a session are left alone, and so is a project any version of which cannot be read.
     * Trashed projects are swept too. Returns how many files were deleted.
     */
    suspend fun sweepMedia(): Int

    /**
     * Adds a row for every project folder the index has none for, from its document or, if that is
     * damaged, its backup or newest snapshot, as an active project. Folders with no readable
     * document are left alone, and rows are never removed or changed. Returns how many were added.
     */
    suspend fun rebuildIndex(): Int

    /**
     * Opens a project for editing. Edits made through the session are saved
     * automatically. Throws [ProjectUnavailableException] if the project
     * cannot be read.
     */
    suspend fun openSession(id: String, scope: CoroutineScope): ProjectSession

    /**
     * The session already open for [id], or null. Change an open project through it, so the
     * screen editing it sees the change and nothing is written behind its back.
     */
    fun activeSession(id: String): ProjectSession?

    /**
     * The project as it is now: the open session's document, edits not yet written included, or
     * else the stored one. Throws [ProjectUnavailableException] if it cannot be read.
     */
    suspend fun document(id: String): ProjectDocument

    suspend fun markOpened(id: String)

    /** Restore points, newest first. */
    suspend fun history(id: String): List<SnapshotInfo>

    /** Writes a `.ffproj` project file (document only; media stays where it is). */
    suspend fun exportTo(id: String, out: OutputStream)

    /** Reads a `.ffproj` file into a new project and returns its id. */
    suspend fun importFrom(input: InputStream): String

    suspend fun setThumbnail(id: String, jpeg: ByteArray)
}

class ProjectUnavailableException(val projectId: String, val reason: Reason) :
    Exception("Project $projectId is ${reason.name.lowercase()}") {
    enum class Reason { MISSING, UNREADABLE }
}
