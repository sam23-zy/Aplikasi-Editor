package com.frameflow.studio.core.data.project

import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectJson
import java.io.File
import java.util.concurrent.ConcurrentHashMap

sealed interface DocumentReadResult {
    data class Ok(val document: ProjectDocument) : DocumentReadResult

    /** The main file was damaged; [document] came from [source]. */
    data class Recovered(val document: ProjectDocument, val source: RecoverySource) : DocumentReadResult

    data object Missing : DocumentReadResult

    data object Unreadable : DocumentReadResult
}

enum class RecoverySource { BACKUP, SNAPSHOT }

data class SnapshotInfo(
    val fileName: String,
    val createdAtMillis: Long,
    val reason: String,
    val sizeBytes: Long,
)

/**
 * Stores each project in its own folder:
 *
 * ```
 * <root>/<id>/project.json        current document (atomic writes)
 *            /project.json.bak    the version before the last write
 *            /snapshots/<time>-<reason>.json   up to 20 restore points
 *            /thumbnail-<v>.jpg   cover image for lists
 * ```
 *
 * Reads fall back from the document to the backup to the newest readable
 * snapshot, so an interrupted save never loses a project.
 */
class ProjectDocumentStore(private val rootDir: File) {
    private val locks = ConcurrentHashMap<String, Any>()

    fun projectDir(id: String): File {
        require(ID_PATTERN.matches(id)) { "Invalid project id" }
        return File(rootDir, id)
    }

    /** The current cover image, or null when none has been made yet. */
    fun thumbnailFile(id: String): File? = thumbnailFiles(id).firstOrNull()

    /**
     * Saves a new cover image. Each version gets its own file name so image
     * caches never show an outdated cover; older versions are removed.
     */
    fun writeThumbnail(id: String, jpeg: ByteArray, version: Long): File = withLock(id) {
        val file = File(projectDir(id), "$THUMBNAIL_PREFIX$version$THUMBNAIL_SUFFIX")
        AtomicFileWriter.write(file, jpeg)
        thumbnailFiles(id).filter { it != file }.forEach { it.delete() }
        file
    }

    /** Newest first. */
    private fun thumbnailFiles(id: String): List<File> =
        projectDir(id).listFiles { file -> file.isFile && THUMBNAIL_NAME.matches(file.name) }
            ?.sortedByDescending { it.name.removePrefix(THUMBNAIL_PREFIX).removeSuffix(THUMBNAIL_SUFFIX).toLongOrNull() ?: 0L }
            .orEmpty()

    private fun documentFile(id: String) = File(projectDir(id), DOCUMENT)
    private fun backupFile(id: String) = File(projectDir(id), DOCUMENT + BACKUP_SUFFIX)
    private fun snapshotDir(id: String) = File(projectDir(id), SNAPSHOTS)

    fun write(document: ProjectDocument) = withLock(document.id) {
        AtomicFileWriter.write(documentFile(document.id), encode(document), backup = backupFile(document.id))
    }

    fun read(id: String): DocumentReadResult = withLock(id) {
        val dir = projectDir(id)
        if (!dir.isDirectory) return@withLock DocumentReadResult.Missing
        val main = documentFile(id)
        decodeOrNull(main)?.let { return@withLock DocumentReadResult.Ok(it) }

        // A save that stopped between "move old file away" and "move new file in"
        // leaves a complete temp file: finish that save.
        val temp = AtomicFileWriter.tempFileFor(main)
        if (!main.exists()) {
            decodeOrNull(temp)?.let { document ->
                AtomicFileWriter.move(temp, main)
                return@withLock DocumentReadResult.Ok(document)
            }
        }

        val recovered = decodeOrNull(backupFile(id))?.let { it to RecoverySource.BACKUP }
            ?: newestReadableSnapshot(id)?.let { it to RecoverySource.SNAPSHOT }
        if (recovered == null) {
            return@withLock if (main.exists() || backupFile(id).exists() || temp.exists()) {
                DocumentReadResult.Unreadable
            } else {
                DocumentReadResult.Missing
            }
        }
        // Keep the damaged file for diagnosis, then make the recovered version current
        // without overwriting the good backup.
        if (main.exists()) AtomicFileWriter.move(main, File(dir, DOCUMENT + DAMAGED_SUFFIX))
        AtomicFileWriter.write(main, encode(recovered.first))
        DocumentReadResult.Recovered(recovered.first, recovered.second)
    }

    /** Saves a restore point and keeps only the newest [MAX_SNAPSHOTS]. */
    fun snapshot(document: ProjectDocument, reason: String, nowMillis: Long) = withLock(document.id) {
        val dir = snapshotDir(document.id)
        val safeReason = reason.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "manual" }
        var name = "%013d-%s.json".format(nowMillis, safeReason)
        var counter = 1
        while (File(dir, name).exists()) name = "%013d-%s-%d.json".format(nowMillis, safeReason, counter++)
        AtomicFileWriter.write(File(dir, name), encode(document))
        snapshotFiles(document.id).drop(MAX_SNAPSHOTS).forEach { it.delete() }
    }

    /** Newest first. */
    fun listSnapshots(id: String): List<SnapshotInfo> = snapshotFiles(id).map { file ->
        val stem = file.name.removeSuffix(".json")
        SnapshotInfo(
            fileName = file.name,
            createdAtMillis = stem.substringBefore('-').toLongOrNull() ?: file.lastModified(),
            reason = stem.substringAfter('-', missingDelimiterValue = ""),
            sizeBytes = file.length(),
        )
    }

    fun readSnapshot(id: String, fileName: String): ProjectDocument {
        require(SNAPSHOT_NAME.matches(fileName)) { "Invalid snapshot name" }
        return ProjectJson.decode(File(snapshotDir(id), fileName).readText())
    }

    /** Copies the current document, thumbnail and the project's own media; history is not copied. */
    fun copyProject(fromId: String, toId: String) {
        val target = projectDir(toId)
        require(!target.exists()) { "Project $toId already exists" }
        withLock(fromId) {
            target.mkdirs()
            documentFile(fromId).takeIf { it.isFile }?.copyTo(documentFile(toId))
            thumbnailFile(fromId)?.let { it.copyTo(File(target, it.name)) }
            File(projectDir(fromId), MEDIA_DIR).takeIf { it.isDirectory }?.copyRecursively(File(target, MEDIA_DIR))
        }
    }

    fun delete(id: String) {
        withLock(id) { projectDir(id).deleteRecursively() }
        locks.remove(id)
    }

    /** The projects on disk: every folder under the root whose name is a valid id, in name order. */
    fun projectIds(): List<String> =
        rootDir.listFiles { file -> file.isDirectory && ID_PATTERN.matches(file.name) }
            ?.map { it.name }
            ?.sorted()
            .orEmpty()

    /**
     * Deletes the project's own media files that no version of it names, and returns how many.
     *
     * The names kept are every `ff-project:` name in the document, its backup, its snapshots and
     * any other copy beside the document (a temporary or a damaged one). If the document is
     * missing, or it, its backup or any snapshot does not decode, nothing is deleted. Only files
     * directly in the media folder and last written before [modifiedBeforeMillis] are deleted.
     */
    fun sweepMedia(id: String, modifiedBeforeMillis: Long): Int = withLock(id) {
        val dir = projectDir(id)
        val document = documentFile(id)
        val versions = listOf(document) + listOfNotNull(backupFile(id).takeIf { it.exists() }) + snapshotFiles(id)
        if (!document.isFile || versions.any { decodeOrNull(it) == null }) return@withLock 0
        val copies = dir.listFiles { file -> file.isFile && file.name.startsWith(DOCUMENT) }.orEmpty()
        val snapshotDirFiles = snapshotDir(id).listFiles { file -> file.isFile }.orEmpty()
        val kept = (versions + copies + snapshotDirFiles).flatMapTo(HashSet()) { file -> projectFileNamesIn(file) }
        val media = File(dir, MEDIA_DIR).listFiles { file -> file.isFile }.orEmpty()
        media.count { file -> file.name !in kept && file.lastModified() < modifiedBeforeMillis && file.delete() }
    }

    private fun projectFileNamesIn(file: File): List<String> =
        PROJECT_FILE_REFERENCE.findAll(file.readText(Charsets.UTF_8)).map { it.groupValues[1] }.toList()

    /** Bytes used by all projects (documents, history and thumbnails). */
    fun sizeBytes(): Long = rootDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    private fun snapshotFiles(id: String): List<File> =
        snapshotDir(id).listFiles { file -> file.isFile && SNAPSHOT_NAME.matches(file.name) }
            ?.sortedByDescending { it.name }
            .orEmpty()

    private fun newestReadableSnapshot(id: String): ProjectDocument? =
        snapshotFiles(id).firstNotNullOfOrNull { decodeOrNull(it) }

    private fun encode(document: ProjectDocument) = ProjectJson.encode(document).toByteArray(Charsets.UTF_8)

    private fun decodeOrNull(file: File): ProjectDocument? {
        if (!file.isFile || file.length() == 0L) return null
        return try {
            ProjectJson.decode(file.readText(Charsets.UTF_8))
        } catch (_: Exception) {
            null
        }
    }

    private inline fun <T> withLock(id: String, block: () -> T): T =
        synchronized(locks.getOrPut(id) { Any() }) { block() }

    companion object {
        const val MAX_SNAPSHOTS = 20
        private const val DOCUMENT = "project.json"
        private const val BACKUP_SUFFIX = ".bak"
        private const val DAMAGED_SUFFIX = ".damaged"
        private const val SNAPSHOTS = "snapshots"

        /** The project's own media, such as recordings; see `OwnedMedia`. */
        private const val MEDIA_DIR = "media"
        private const val THUMBNAIL_PREFIX = "thumbnail-"
        private const val THUMBNAIL_SUFFIX = ".jpg"
        private val THUMBNAIL_NAME = Regex("thumbnail-\\d+\\.jpg")
        private val ID_PATTERN = Regex("[A-Za-z0-9_-]{1,64}")
        private val SNAPSHOT_NAME = Regex("\\d{13}-[a-z0-9-]+\\.json")

        /** A project's own file named in a document: `ff-project:<file name>`; see `OwnedMedia`. */
        private val PROJECT_FILE_REFERENCE = Regex("ff-project:([A-Za-z0-9._-]{1,100})")
    }
}
