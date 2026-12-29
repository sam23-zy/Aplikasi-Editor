package com.frameflow.studio.core.testing

import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.data.project.ProjectFileCodec
import com.frameflow.studio.core.data.project.ProjectRepository
import com.frameflow.studio.core.data.project.ProjectSession
import com.frameflow.studio.core.data.project.ProjectSessionStorage
import com.frameflow.studio.core.data.project.ProjectUnavailableException
import com.frameflow.studio.core.data.project.RecoverySource
import com.frameflow.studio.core.data.project.SnapshotInfo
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
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** An in-memory [ProjectRepository] that behaves like the real one, for unit tests. */
class FakeProjectRepository(var now: Long = 1_000_000L) : ProjectRepository {

    data class Entry(
        val document: ProjectDocument,
        val deletedAt: Long? = null,
        val exportedAt: Long? = null,
        val thumbnailPath: String? = null,
        val lastOpenedAt: Long? = null,
    )

    val entries = MutableStateFlow<Map<String, Entry>>(emptyMap())
    val snapshots = mutableMapOf<String, MutableList<Pair<SnapshotInfo, ProjectDocument>>>()
    var purgeCalls = 0
        private set
    var sweepCalls = 0
        private set
    private val housekeepingCalls = mutableListOf<String>()

    /** The housekeeping calls made, in order: `rebuildIndex`, `purgeTrash` and `sweepMedia`. */
    val housekeeping: List<String> get() = housekeepingCalls.toList()

    /** Thrown by the next [purgeTrash], once. */
    var purgeFailure: Exception? = null

    /** Thrown by [openSession] for every project. */
    var openFailure: Exception? = null

    /** Reported by sessions opened from now on, as if the document had to be recovered. */
    var recovery: RecoverySource? = null

    /** Thrown by every session save while set, as a full disk would. */
    var saveFailure: Exception? = null

    /** Thrown by [createProject] while set, as a full disk would. */
    var createFailure: Exception? = null

    private var nextId = 0

    /** A fresh id, never one already in the repository (tests also [put] projects by id). */
    fun newId(): String {
        var id: String
        do {
            id = "p${++nextId}"
        } while (id in entries.value)
        return id
    }

    /** Puts [document] in the repository as it is. */
    fun put(document: ProjectDocument, deletedAt: Long? = null, exportedAt: Long? = null) {
        entries.update { it + (document.id to Entry(document, deletedAt = deletedAt, exportedAt = exportedAt)) }
    }

    /** The document as stored, whatever an open session holds. */
    fun stored(id: String): ProjectDocument? = entries.value[id]?.document

    override fun observeProjects(): Flow<List<ProjectSummary>> = entries.map { all ->
        all.values.filter { it.deletedAt == null }
            .sortedByDescending { it.document.updatedAtMillis }
            .map { it.summary() }
    }

    override fun observeTrash(): Flow<List<ProjectSummary>> = entries.map { all ->
        all.values.filter { it.deletedAt != null }
            .sortedByDescending { it.deletedAt }
            .map { it.summary() }
    }

    override fun observeSummary(id: String): Flow<ProjectSummary?> = entries.map { it[id]?.summary() }

    override suspend fun createProject(
        type: ProjectType,
        assets: List<MediaAsset>,
        settings: AppSettings,
        name: String?,
    ): String {
        createFailure?.let { throw it }
        val id = newId()
        val aspect = when (type) {
            ProjectType.VIDEO -> CanvasRules.resolveAspect(settings.defaultAspect, assets)
            ProjectType.PHOTO -> assets.firstOrNull { it.kind == MediaKind.IMAGE }?.let(CanvasRules::photoAspect)
                ?: AspectRatio.Portrait9x16
        }
        val base = ProjectDocument(
            id = id,
            name = name ?: "Project $id",
            type = type,
            canvas = Canvas(aspect, settings.defaultResolution, settings.defaultFrameRate),
            createdAtMillis = now,
            updatedAtMillis = now,
        )
        var clip = 0
        val document = when (type) {
            ProjectType.VIDEO -> base.appendAssets(assets, settings.photoDurationUs, { "$id-c${++clip}" }, now)
            ProjectType.PHOTO -> base.copy(assets = assets.filter { it.kind == MediaKind.IMAGE }.take(1))
        }
        put(document)
        return id
    }

    override suspend fun createProject(document: ProjectDocument): String {
        createFailure?.let { throw it }
        val id = newId()
        put(document.copy(id = id, createdAtMillis = now, updatedAtMillis = now))
        return id
    }

    override suspend fun rename(id: String, name: String) {
        require(name.isNotBlank()) { "Project name cannot be blank" }
        modify(id) { it.copy(document = it.document.renamed(name.trim(), now)) }
    }

    override suspend fun duplicate(id: String): String {
        val source = entries.value[id] ?: throw missing(id)
        val copyId = newId()
        put(source.document.copy(id = copyId, name = "${source.document.name} (copy)", createdAtMillis = now, updatedAtMillis = now))
        return copyId
    }

    // Like the real database update, trash changes to an unknown project do nothing.
    override suspend fun moveToTrash(id: String) = modifyIfPresent(id) { it.copy(deletedAt = now) }

    override suspend fun restoreFromTrash(id: String) = modifyIfPresent(id) { it.copy(deletedAt = null) }

    override suspend fun deletePermanently(id: String) {
        entries.update { it - id }
    }

    override suspend fun emptyTrash() {
        entries.update { all -> all.filterValues { it.deletedAt == null } }
    }

    override suspend fun purgeTrash(olderThanMillis: Long): Int {
        purgeCalls++
        housekeepingCalls += "purgeTrash"
        purgeFailure?.let {
            purgeFailure = null
            throw it
        }
        val expired = entries.value.filterValues { it.deletedAt != null && it.deletedAt <= now - olderThanMillis }.keys
        entries.update { it - expired }
        return expired.size
    }

    /** Every project here has its entry: nothing to add. */
    override suspend fun rebuildIndex(): Int {
        housekeepingCalls += "rebuildIndex"
        return 0
    }

    /** Projects here keep no media files: nothing to sweep. */
    override suspend fun sweepMedia(): Int {
        sweepCalls++
        housekeepingCalls += "sweepMedia"
        return 0
    }

    override suspend fun openSession(id: String, scope: CoroutineScope): ProjectSession {
        openFailure?.let { throw it }
        val entry = entries.value[id] ?: throw ProjectUnavailableException(id, ProjectUnavailableException.Reason.MISSING)
        val session = ProjectSession(
            initial = entry.document,
            recovered = recovery,
            scope = scope,
            closeScope = scope,
            storage = Storage(id),
            clock = Clock { now },
            lastSnapshotAtMillis = now,
        )
        openedSessions += id to session
        return session
    }

    /** Every session opened, in order: project id to session. */
    val openedSessions = mutableListOf<Pair<String, ProjectSession>>()

    override fun activeSession(id: String): ProjectSession? =
        openedSessions.lastOrNull { it.first == id }?.second?.takeIf { it.isOpen }

    override suspend fun document(id: String): ProjectDocument = activeSession(id)?.document?.value
        ?: stored(id)
        ?: throw ProjectUnavailableException(id, ProjectUnavailableException.Reason.MISSING)

    override suspend fun markOpened(id: String) = modifyIfPresent(id) { it.copy(lastOpenedAt = now) }

    override suspend fun history(id: String): List<SnapshotInfo> =
        snapshots[id].orEmpty().map { it.first }.sortedByDescending { it.createdAtMillis }

    override suspend fun exportTo(id: String, out: OutputStream) {
        val entry = entries.value[id] ?: throw missing(id)
        out.write(ProjectFileCodec.encode(entry.document, now).toByteArray())
    }

    override suspend fun importFrom(input: InputStream): String {
        val document = ProjectFileCodec.decode(input.readBytes().decodeToString())
        val id = newId()
        put(document.copy(id = id, createdAtMillis = now, updatedAtMillis = now, editorState = EditorState()))
        return id
    }

    /** The latest cover set for each project. */
    val thumbnails = mutableMapOf<String, ByteArray>()

    override suspend fun setThumbnail(id: String, jpeg: ByteArray) {
        modify(id) { it.copy(thumbnailPath = "/thumbnails/$id.jpg") }
        thumbnails[id] = jpeg
    }

    private fun modify(id: String, change: (Entry) -> Entry) {
        entries.update { all ->
            val entry = all[id] ?: throw missing(id)
            all + (id to change(entry))
        }
    }

    private fun modifyIfPresent(id: String, change: (Entry) -> Entry) {
        entries.update { all -> all[id]?.let { all + (id to change(it)) } ?: all }
    }

    /** What the real repository throws for a project whose document is gone. */
    private fun missing(id: String) = ProjectUnavailableException(id, ProjectUnavailableException.Reason.MISSING)

    private fun Entry.summary() = ProjectSummary(
        id = document.id,
        name = document.name,
        type = document.type,
        createdAtMillis = document.createdAtMillis,
        updatedAtMillis = document.updatedAtMillis,
        lastOpenedAtMillis = lastOpenedAt,
        durationUs = document.durationUs,
        aspectRatio = document.canvas.aspectRatio,
        clipCount = document.clipCount,
        thumbnailPath = thumbnailPath,
        exportedAtMillis = exportedAt,
        deletedAtMillis = deletedAt,
    )

    private inner class Storage(private val id: String) : ProjectSessionStorage {
        override suspend fun save(document: ProjectDocument, structural: Boolean) {
            saveFailure?.let { throw it }
            entries.update { all ->
                val entry = all[id] ?: Entry(document)
                all + (id to entry.copy(document = document))
            }
        }

        override suspend fun snapshot(document: ProjectDocument, reason: String) {
            val info = SnapshotInfo("%013d-$reason.json".format(now), now, reason, 1)
            snapshots.getOrPut(id) { mutableListOf() } += info to document
        }

        override suspend fun readSnapshot(fileName: String): ProjectDocument =
            snapshots[id].orEmpty().firstOrNull { it.first.fileName == fileName }?.second
                ?: throw java.io.FileNotFoundException(fileName)
    }
}
