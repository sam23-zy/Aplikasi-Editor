package com.frameflow.studio.core.data.project

import android.content.Context
import android.util.Log
import com.frameflow.studio.core.common.ApplicationScope
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.data.R
import com.frameflow.studio.core.database.ProjectDao
import com.frameflow.studio.core.database.ProjectEntity
import com.frameflow.studio.core.model.AppSettings
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.CanvasRules
import com.frameflow.studio.core.model.EditorState
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectSummary
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.appendAssets
import com.frameflow.studio.core.model.renamed
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.InputStream
import java.io.OutputStream
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Projects live as documents in [ProjectDocumentStore] (the source of truth)
 * with a Room index for fast lists. Every write goes through a per-project
 * lock, and while a project is open its [ProjectSession] is the only writer.
 */
@Singleton
class DefaultProjectRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dao: ProjectDao,
    private val store: ProjectDocumentStore,
    private val clock: Clock,
    private val ids: IdGenerator,
    @param:IoDispatcher private val io: CoroutineDispatcher,
    @param:ApplicationScope private val appScope: CoroutineScope,
) : ProjectRepository {
    private val sessions = ConcurrentHashMap<String, ProjectSession>()
    private val locks = ConcurrentHashMap<String, Mutex>()

    private fun lockFor(id: String) = locks.getOrPut(id) { Mutex() }

    override fun observeProjects(): Flow<List<ProjectSummary>> =
        dao.observeActive().map { rows -> rows.map { it.toSummary() } }

    override fun observeTrash(): Flow<List<ProjectSummary>> =
        dao.observeDeleted().map { rows -> rows.map { it.toSummary() } }

    override fun observeSummary(id: String): Flow<ProjectSummary?> = dao.observe(id).map { it?.toSummary() }

    override suspend fun createProject(
        type: ProjectType,
        assets: List<MediaAsset>,
        settings: AppSettings,
        name: String?,
    ): String {
        val id = ids.newId()
        val now = clock.nowMillis()
        val aspect = when (type) {
            ProjectType.VIDEO -> CanvasRules.resolveAspect(settings.defaultAspect, assets)
            ProjectType.PHOTO -> assets.firstOrNull { it.kind == MediaKind.IMAGE }
                ?.let(CanvasRules::photoAspect) ?: AspectRatio.Portrait9x16
        }
        val base = ProjectDocument(
            id = id,
            name = name?.trim()?.takeIf { it.isNotEmpty() } ?: defaultName(now),
            type = type,
            canvas = Canvas(aspect, settings.defaultResolution, settings.defaultFrameRate),
            createdAtMillis = now,
            updatedAtMillis = now,
        )
        val document = when (type) {
            ProjectType.VIDEO -> base.appendAssets(assets, settings.photoDurationUs, ids::newId, now)
            ProjectType.PHOTO -> base.copy(assets = assets.filter { it.kind == MediaKind.IMAGE }.take(1))
        }
        save(document, now)
        return id
    }

    override suspend fun createProject(document: ProjectDocument): String {
        val id = ids.newId()
        val now = clock.nowMillis()
        save(document.copy(id = id, createdAtMillis = now, updatedAtMillis = now), now)
        return id
    }

    /** Writes a new project's document, its first snapshot and its row, under its lock. */
    private suspend fun save(document: ProjectDocument, now: Long) {
        lockFor(document.id).withLock {
            withContext(io) {
                store.write(document)
                store.snapshot(document, "created", now)
            }
            dao.upsert(document.toEntity(previous = null))
        }
    }

    override suspend fun rename(id: String, name: String) {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Project name cannot be blank" }
        val session = sessions[id]
        if (session != null) {
            session.edit { it.renamed(trimmed, clock.nowMillis()) }
            session.flush()
        } else {
            updateDocument(id) { it.renamed(trimmed, clock.nowMillis()) }
        }
    }

    override suspend fun duplicate(id: String): String {
        sessions[id]?.flush()
        val source = readDocument(id)
        val newId = ids.newId()
        val now = clock.nowMillis()
        val copy = source.copy(
            id = newId,
            name = context.getString(R.string.project_copy_name, source.name).take(MAX_NAME_LENGTH),
            createdAtMillis = now,
            updatedAtMillis = now,
            editorState = EditorState(),
        )
        lockFor(newId).withLock {
            val thumbnail = withContext(io) {
                store.copyProject(id, newId)
                store.write(copy)
                store.snapshot(copy, "created", now)
                store.thumbnailFile(newId)
            }
            dao.upsert(copy.toEntity(previous = null).copy(thumbnailPath = thumbnail?.absolutePath))
        }
        return newId
    }

    override suspend fun moveToTrash(id: String) = dao.moveToTrash(id, clock.nowMillis())

    override suspend fun restoreFromTrash(id: String) = dao.restore(id)

    override suspend fun deletePermanently(id: String) {
        lockFor(id).withLock {
            withContext(io) { store.delete(id) }
            dao.delete(id)
        }
        locks.remove(id)
    }

    override suspend fun emptyTrash() {
        dao.getDeletedBefore(Long.MAX_VALUE).forEach { deletePermanently(it.id) }
    }

    override suspend fun purgeTrash(olderThanMillis: Long): Int {
        val expired = dao.getDeletedBefore(clock.nowMillis() - olderThanMillis)
        expired.forEach { deletePermanently(it.id) }
        return expired.size
    }

    override suspend fun rebuildIndex(): Int {
        var added = 0
        for (id in withContext(io) { store.projectIds() }) {
            added += try {
                lockFor(id).withLock { indexIfMissing(id) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not index project $id", e)
                0
            }
        }
        return added
    }

    /** Adds the row of the project in folder [id] if it has none; returns 1 if it added one. */
    private suspend fun indexIfMissing(id: String): Int {
        if (dao.get(id) != null) return 0
        val document = when (val read = withContext(io) { store.read(id) }) {
            is DocumentReadResult.Ok -> read.document
            is DocumentReadResult.Recovered -> read.document
            DocumentReadResult.Missing, DocumentReadResult.Unreadable -> return 0
        }
        val fixed = if (document.id == id) document else document.copy(id = id)
        val thumbnail = withContext(io) { store.thumbnailFile(id) }
        dao.upsert(fixed.toEntity(previous = null).copy(thumbnailPath = thumbnail?.absolutePath))
        return 1
    }

    override suspend fun sweepMedia(): Int {
        val modifiedBefore = clock.nowMillis() - MEDIA_SWEEP_MIN_AGE_MILLIS
        var deleted = 0
        for (id in withContext(io) { store.projectIds() }) {
            deleted += try {
                lockFor(id).withLock {
                    // A session's document may name files it has not saved yet.
                    if (sessions[id] != null) 0 else withContext(io) { store.sweepMedia(id, modifiedBefore) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The next start tries again; one project's trouble must not stop the others.
                Log.w(TAG, "Could not sweep the media of project $id", e)
                0
            }
        }
        return deleted
    }

    override suspend fun openSession(id: String, scope: CoroutineScope): ProjectSession {
        sessions.remove(id)?.let { previous ->
            previous.close()
            previous.awaitClosed()
        }
        val (document, recovered) = lockFor(id).withLock {
            val read = withContext(io) { store.read(id) }
            val (loaded, source) = when (read) {
                is DocumentReadResult.Ok -> read.document to null
                is DocumentReadResult.Recovered -> read.document to read.source
                DocumentReadResult.Missing -> throw ProjectUnavailableException(id, ProjectUnavailableException.Reason.MISSING)
                DocumentReadResult.Unreadable ->
                    throw ProjectUnavailableException(id, ProjectUnavailableException.Reason.UNREADABLE)
            }
            val fixed = if (loaded.id == id) loaded else loaded.copy(id = id)
            if (source != null) dao.upsert(fixed.toEntity(dao.get(id)))
            fixed to source
        }
        val now = clock.nowMillis()
        val newest = withContext(io) { store.listSnapshots(id).firstOrNull() }
        val lastSnapshotAt = if (newest == null || newest.createdAtMillis < document.updatedAtMillis) {
            withContext(io) { store.snapshot(document, "open", now) }
            now
        } else {
            newest.createdAtMillis
        }
        dao.markOpened(id, now)
        val session = ProjectSession(
            initial = document,
            recovered = recovered,
            scope = scope,
            closeScope = appScope,
            storage = SessionStorage(id),
            clock = clock,
            lastSnapshotAtMillis = lastSnapshotAt,
            onClosed = { closedSession -> sessions.remove(id, closedSession) },
        )
        sessions[id] = session
        return session
    }

    override fun activeSession(id: String): ProjectSession? = sessions[id]?.takeIf { it.isOpen }

    override suspend fun document(id: String): ProjectDocument = activeSession(id)?.document?.value ?: readDocument(id)

    override suspend fun markOpened(id: String) = dao.markOpened(id, clock.nowMillis())

    override suspend fun history(id: String): List<SnapshotInfo> = withContext(io) { store.listSnapshots(id) }

    override suspend fun exportTo(id: String, out: OutputStream) {
        sessions[id]?.flush()
        val document = readDocument(id)
        withContext(io) {
            out.write(ProjectFileCodec.encode(document, clock.nowMillis()).toByteArray(Charsets.UTF_8))
            out.flush()
        }
    }

    override suspend fun importFrom(input: InputStream): String {
        val text = withContext(io) { input.readAtMost(ProjectFileCodec.MAX_BYTES).toString(Charsets.UTF_8) }
        val source = ProjectFileCodec.decode(text)
        val newId = ids.newId()
        val now = clock.nowMillis()
        val imported = source.copy(
            id = newId,
            createdAtMillis = now,
            updatedAtMillis = now,
            editorState = EditorState(),
        )
        lockFor(newId).withLock {
            withContext(io) {
                store.write(imported)
                store.snapshot(imported, "imported", now)
            }
            dao.upsert(imported.toEntity(previous = null))
        }
        return newId
    }

    override suspend fun setThumbnail(id: String, jpeg: ByteArray) {
        val file = withContext(io) { store.writeThumbnail(id, jpeg, clock.nowMillis()) }
        dao.setThumbnail(id, file.absolutePath)
    }

    private suspend fun readDocument(id: String): ProjectDocument {
        val document = when (val read = withContext(io) { store.read(id) }) {
            is DocumentReadResult.Ok -> read.document
            is DocumentReadResult.Recovered -> read.document
            DocumentReadResult.Missing -> throw ProjectUnavailableException(id, ProjectUnavailableException.Reason.MISSING)
            DocumentReadResult.Unreadable ->
                throw ProjectUnavailableException(id, ProjectUnavailableException.Reason.UNREADABLE)
        }
        return if (document.id == id) document else document.copy(id = id)
    }

    private suspend fun updateDocument(id: String, transform: (ProjectDocument) -> ProjectDocument) {
        lockFor(id).withLock {
            val updated = transform(readDocument(id))
            withContext(io) { store.write(updated) }
            dao.upsert(updated.toEntity(dao.get(id)))
        }
    }

    private fun defaultName(nowMillis: Long): String =
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(nowMillis))

    /** Writes done by an open session. */
    private inner class SessionStorage(private val id: String) : ProjectSessionStorage {
        override suspend fun save(document: ProjectDocument, structural: Boolean) {
            lockFor(id).withLock {
                withContext(io) { store.write(document) }
                if (structural) dao.upsert(document.toEntity(dao.get(id)))
            }
        }

        override suspend fun snapshot(document: ProjectDocument, reason: String) {
            withContext(io) { store.snapshot(document, reason, clock.nowMillis()) }
        }

        override suspend fun readSnapshot(fileName: String): ProjectDocument =
            withContext(io) { store.readSnapshot(id, fileName) }
    }

    private companion object {
        const val MAX_NAME_LENGTH = 80
        const val TAG = "ProjectRepository"
    }
}

/** Reads the whole stream, failing if it is longer than [limit] bytes. */
private fun InputStream.readAtMost(limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    while (true) {
        val read = read(buffer)
        if (read < 0) break
        out.write(buffer, 0, read)
        if (out.size() > limit) throw InvalidProjectFileException(damaged = false)
    }
    return out.toByteArray()
}

internal fun ProjectDocument.toEntity(previous: ProjectEntity?) = ProjectEntity(
    id = id,
    name = name,
    type = type,
    createdAt = createdAtMillis,
    updatedAt = updatedAtMillis,
    lastOpenedAt = previous?.lastOpenedAt,
    durationUs = durationUs,
    aspectWidth = canvas.aspectRatio.width,
    aspectHeight = canvas.aspectRatio.height,
    clipCount = clipCount,
    thumbnailPath = previous?.thumbnailPath,
    exportedAt = previous?.exportedAt,
    deletedAt = previous?.deletedAt,
)

internal fun ProjectEntity.toSummary() = ProjectSummary(
    id = id,
    name = name,
    type = type,
    createdAtMillis = createdAt,
    updatedAtMillis = updatedAt,
    lastOpenedAtMillis = lastOpenedAt,
    durationUs = durationUs,
    aspectRatio = AspectRatio(aspectWidth.coerceAtLeast(1), aspectHeight.coerceAtLeast(1)),
    clipCount = clipCount,
    thumbnailPath = thumbnailPath,
    exportedAtMillis = exportedAt,
    deletedAtMillis = deletedAt,
)
