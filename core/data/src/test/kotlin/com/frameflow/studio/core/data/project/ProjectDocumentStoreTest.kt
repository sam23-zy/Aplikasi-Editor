package com.frameflow.studio.core.data.project

import com.frameflow.studio.core.data.testDocument
import com.frameflow.studio.core.data.testVideo
import com.frameflow.studio.core.model.OwnedMedia
import com.frameflow.studio.core.model.ProjectJson
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ProjectDocumentStoreTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val store by lazy { ProjectDocumentStore(tmp.newFolder("projects")) }

    private fun documentFile(id: String) = File(store.projectDir(id), "project.json")

    @Test
    fun writeThenRead_returnsTheSameDocument() {
        val doc = testDocument()
        store.write(doc)

        assertEquals(DocumentReadResult.Ok(doc), store.read("p1"))
    }

    @Test
    fun unknownProject_isMissing() {
        assertEquals(DocumentReadResult.Missing, store.read("nope"))
    }

    @Test
    fun truncatedDocument_recoversFromBackup() {
        store.write(testDocument(name = "First", updatedAt = 1_000))
        store.write(testDocument(name = "Second", updatedAt = 2_000))
        val file = documentFile("p1")
        file.writeText(file.readText().take(40))

        val result = store.read("p1")

        assertIs<DocumentReadResult.Recovered>(result)
        assertEquals(RecoverySource.BACKUP, result.source)
        assertEquals("First", result.document.name)
    }

    @Test
    fun recovery_isWrittenBack_soTheNextReadIsClean() {
        store.write(testDocument(name = "First"))
        store.write(testDocument(name = "Second"))
        documentFile("p1").writeText("{")

        store.read("p1")

        val again = store.read("p1")
        assertIs<DocumentReadResult.Ok>(again)
        assertEquals("First", again.document.name)
    }

    @Test
    fun documentAndBackupBroken_recoversFromNewestSnapshot() {
        store.write(testDocument(name = "Old"))
        store.snapshot(testDocument(name = "Snap A"), reason = "open", nowMillis = 5_000)
        store.snapshot(testDocument(name = "Snap B"), reason = "open", nowMillis = 6_000)
        documentFile("p1").writeText("garbage")
        File(store.projectDir("p1"), "project.json.bak").writeText("garbage")

        val result = store.read("p1")

        assertIs<DocumentReadResult.Recovered>(result)
        assertEquals(RecoverySource.SNAPSHOT, result.source)
        assertEquals("Snap B", result.document.name)
    }

    @Test
    fun nothingReadable_isUnreadable() {
        store.write(testDocument())
        documentFile("p1").writeText("garbage")

        assertEquals(DocumentReadResult.Unreadable, store.read("p1"))
    }

    @Test
    fun interruptedCommit_usesTheCompleteTempFile() {
        val doc = testDocument(name = "Newest")
        store.write(testDocument(name = "Older"))
        documentFile("p1").delete()
        File(store.projectDir("p1"), "project.json.tmp").writeText(ProjectJson.encode(doc))

        assertEquals(DocumentReadResult.Ok(doc), store.read("p1"))
        assertTrue(documentFile("p1").exists())
    }

    @Test
    fun snapshots_keepTheNewestTwenty_newestFirst() {
        repeat(25) { i -> store.snapshot(testDocument(name = "v$i"), reason = "autosave", nowMillis = 10_000L + i) }

        val snapshots = store.listSnapshots("p1")

        assertEquals(20, snapshots.size)
        assertEquals(10_024L, snapshots.first().createdAtMillis)
        assertEquals(10_005L, snapshots.last().createdAtMillis)
        assertEquals("v24", store.readSnapshot("p1", snapshots.first().fileName).name)
        assertEquals(20, File(store.projectDir("p1"), "snapshots").listFiles()!!.size)
    }

    @Test
    fun readSnapshot_rejectsPathsOutsideTheSnapshotFolder() {
        store.write(testDocument())

        assertFailsWith<IllegalArgumentException> { store.readSnapshot("p1", "../project.json") }
    }

    @Test
    fun copyProject_copiesDocumentAndThumbnailButNotHistory() {
        store.write(testDocument())
        store.snapshot(testDocument(), reason = "open", nowMillis = 5_000)
        store.writeThumbnail("p1", byteArrayOf(1, 2, 3), version = 7)

        store.copyProject("p1", "p2")

        assertTrue(File(store.projectDir("p2"), "project.json").exists())
        assertEquals(3L, store.thumbnailFile("p2")?.length())
        assertTrue(store.listSnapshots("p2").isEmpty())
    }

    @Test
    fun copyProject_copiesTheProjectsMedia() {
        store.write(testDocument())
        val media = File(store.projectDir("p1"), "media").apply { mkdirs() }
        File(media, "rec-a1.m4a").writeBytes(byteArrayOf(4, 5, 6))
        File(media, "sub").mkdirs()

        store.copyProject("p1", "p2")

        assertEquals(listOf<Byte>(4, 5, 6), File(store.projectDir("p2"), "media/rec-a1.m4a").readBytes().toList())
        assertTrue(File(store.projectDir("p1"), "media/rec-a1.m4a").exists(), "the original keeps its media")
    }

    @Test
    fun writeThumbnail_replacesThePreviousOneUnderANewName() {
        store.write(testDocument())
        val first = store.writeThumbnail("p1", byteArrayOf(1), version = 1)

        val second = store.writeThumbnail("p1", byteArrayOf(2, 2), version = 2)

        assertTrue(first.name != second.name)
        assertEquals(false, first.exists())
        assertEquals(second, store.thumbnailFile("p1"))
    }

    @Test
    fun noThumbnail_isNull() {
        store.write(testDocument())

        assertEquals(null, store.thumbnailFile("p1"))
    }

    @Test
    fun delete_removesTheProjectFolder_andSizeCountsFiles() {
        store.write(testDocument("a"))
        store.write(testDocument("b"))
        val before = store.sizeBytes()

        store.delete("a")

        assertEquals(DocumentReadResult.Missing, store.read("a"))
        assertTrue(store.sizeBytes() in 1 until before)
    }

    // The media sweep. Files are old unless a test says otherwise.

    private fun naming(vararg files: String, id: String = "p1", name: String = "Trip", updatedAt: Long = 1_000) =
        testDocument(id = id, name = name, updatedAt = updatedAt).copy(
            assets = files.mapIndexed { index, file -> testVideo("a$index", uri = OwnedMedia.projectUri(file)) },
        )

    private fun media(id: String, vararg names: String): List<File> {
        val dir = File(store.projectDir(id), "media").apply { mkdirs() }
        return names.map { name -> File(dir, name).apply { writeText(name); setLastModified(0) } }
    }

    private fun mediaNames(id: String = "p1"): Set<String> =
        File(store.projectDir(id), "media").listFiles()?.filter { it.isFile }?.map { it.name }?.toSet().orEmpty()

    @Test
    fun sweepDeletesOnlyUnreferencedMediaFiles() {
        store.write(naming("rec-1.m4a"))
        media("p1", "rec-1.m4a", "rec-2.m4a")

        assertEquals(1, store.sweepMedia("p1", modifiedBeforeMillis = SWEEP_CUTOFF))
        assertEquals(setOf("rec-1.m4a"), mediaNames())
    }

    @Test
    fun sweepKeepsFilesNamedByTheBackupOrAnySnapshot() {
        store.write(naming("rec-2.m4a", updatedAt = 1_000))
        store.snapshot(naming("rec-3.m4a", updatedAt = 1_500), "edit", nowMillis = 1_600_000_000_000)
        store.write(naming("rec-1.m4a", updatedAt = 2_000))
        media("p1", "rec-1.m4a", "rec-2.m4a", "rec-3.m4a")

        assertEquals(0, store.sweepMedia("p1", modifiedBeforeMillis = SWEEP_CUTOFF))
        assertEquals(setOf("rec-1.m4a", "rec-2.m4a", "rec-3.m4a"), mediaNames())
    }

    @Test
    fun sweepKeepsEverythingWhenASnapshotDoesNotDecode() {
        store.write(naming("rec-1.m4a"))
        store.snapshot(naming("rec-1.m4a"), "edit", nowMillis = 1_600_000_000_000)
        val snapshot = File(store.projectDir("p1"), "snapshots").listFiles()!!.single()
        snapshot.writeText(snapshot.readText().take(40))
        media("p1", "rec-1.m4a", "rec-2.m4a")

        assertEquals(0, store.sweepMedia("p1", modifiedBeforeMillis = SWEEP_CUTOFF))
        assertEquals(setOf("rec-1.m4a", "rec-2.m4a"), mediaNames())
    }

    @Test
    fun sweepKeepsEverythingWhenTheDocumentIsMissing() {
        media("p1", "rec-2.m4a")

        assertEquals(0, store.sweepMedia("p1", modifiedBeforeMillis = SWEEP_CUTOFF))
        assertEquals(setOf("rec-2.m4a"), mediaNames())
    }

    @Test
    fun sweepKeepsFilesNewerThanTheCutoff() {
        store.write(naming())
        val (recent, old) = media("p1", "rec-recent.m4a", "rec-old.m4a")
        recent.setLastModified(SWEEP_CUTOFF + 1)
        old.setLastModified(SWEEP_CUTOFF - 1)

        assertEquals(1, store.sweepMedia("p1", modifiedBeforeMillis = SWEEP_CUTOFF))
        assertEquals(setOf("rec-recent.m4a"), mediaNames())
    }

    @Test
    fun sweepNeverTouchesAnythingOutsideMedia() {
        store.write(naming())
        val dir = store.projectDir("p1")
        val thumbnail = File(dir, "thumbnail-5.jpg").apply { writeText("jpeg"); setLastModified(0) }
        val stray = File(dir, "stray.bin").apply { writeText("stray"); setLastModified(0) }
        val nested = File(dir, "media/sub/rec-9.m4a").apply { parentFile!!.mkdirs(); writeText("nested"); setLastModified(0) }

        assertEquals(0, store.sweepMedia("p1", modifiedBeforeMillis = SWEEP_CUTOFF))
        assertTrue(thumbnail.isFile && stray.isFile && nested.isFile)
    }

    @Test
    fun sweepCountsNamesInADamagedCopy() {
        store.write(naming("rec-1.m4a"))
        File(store.projectDir("p1"), "project.json.damaged").writeText("{\"uri\":\"ff-project:rec-4.m4a\"")
        media("p1", "rec-1.m4a", "rec-4.m4a", "rec-5.m4a")

        assertEquals(1, store.sweepMedia("p1", modifiedBeforeMillis = SWEEP_CUTOFF))
        assertEquals(setOf("rec-1.m4a", "rec-4.m4a"), mediaNames())
    }

    @Test
    fun sweepCountsNamesInATemporaryCopy() {
        store.write(naming("rec-1.m4a"))
        File(store.projectDir("p1"), "project.json.tmp").writeText("ff-project:rec-6.m4a")
        media("p1", "rec-1.m4a", "rec-6.m4a")

        assertEquals(0, store.sweepMedia("p1", modifiedBeforeMillis = SWEEP_CUTOFF))
        assertEquals(setOf("rec-1.m4a", "rec-6.m4a"), mediaNames())
    }

    @Test
    fun projectIdsAreTheFoldersWithValidIds() {
        store.write(naming(id = "p1"))
        store.write(naming(id = "p2"))
        File(store.projectDir("p1").parentFile, "not an id").mkdirs()
        File(store.projectDir("p1").parentFile, "p3").writeText("a file, not a project")

        assertEquals(listOf("p1", "p2"), store.projectIds())
    }

    private companion object {
        /** Well after the files the tests age with setLastModified(0). */
        const val SWEEP_CUTOFF = 1_700_000_000_000L
    }
}
