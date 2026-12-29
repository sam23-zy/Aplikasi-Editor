package com.frameflow.studio.core.data.project

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.data.testAudio
import com.frameflow.studio.core.data.testDocument
import com.frameflow.studio.core.data.testImage
import com.frameflow.studio.core.data.testVideo
import com.frameflow.studio.core.database.FrameflowDatabase
import com.frameflow.studio.core.model.AppSettings
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.Keyframe
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.TextClip
import com.frameflow.studio.core.model.Timeline
import com.frameflow.studio.core.model.Track
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.Transition
import com.frameflow.studio.core.model.TransitionKind
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class DefaultProjectRepositoryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val db = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext(),
        FrameflowDatabase::class.java,
    ).allowMainThreadQueries().build()

    private var now = 1_000_000L
    private var nextId = 0
    private val store by lazy { ProjectDocumentStore(tmp.newFolder("projects")) }

    @After
    fun close() = db.close()

    private fun TestScope.repository() = DefaultProjectRepository(
        context = ApplicationProvider.getApplicationContext(),
        dao = db.projectDao(),
        store = store,
        clock = Clock { now },
        ids = IdGenerator { "id${++nextId}" },
        io = UnconfinedTestDispatcher(testScheduler),
        appScope = backgroundScope,
    )

    private val settings = AppSettings()

    @Test
    fun activeSession_isTheOpenSessionUntilItIsClosed() = runTest {
        val repository = repository()
        val id = repository.createProject(ProjectType.VIDEO, listOf(testVideo("v1")), settings)
        assertNull(repository.activeSession(id))

        val session = repository.openSession(id, backgroundScope)
        assertSame(session, repository.activeSession(id))

        session.close()
        assertNull(repository.activeSession(id))
    }

    @Test
    fun createProject_isListedWithClipsDurationAndADocumentFile() = runTest {
        val repository = repository()

        val id = repository.createProject(
            ProjectType.VIDEO,
            listOf(testVideo("v1", durationUs = 4_000_000), testImage("i1")),
            settings,
        )

        val summary = repository.observeProjects().first().single()
        assertEquals(id, summary.id)
        assertEquals(2, summary.clipCount)
        assertEquals(7_000_000L, summary.durationUs)
        assertEquals(AspectRatio.Landscape16x9, summary.aspectRatio)
        assertTrue(summary.isDraft)
        assertTrue(File(store.projectDir(id), "project.json").isFile)
    }

    @Test
    fun createdDocumentKeepsItsTimelineWithANewId() = runTest {
        val repository = repository()
        val video = testVideo("v1", durationUs = 6_000_000)
        val photo = testImage("i1")
        val song = testAudio("m1", uri = "ff-music:open-road")
        val zoom = listOf(
            Keyframe(0, LayerPlacement(scale = 1.2f)),
            Keyframe(3_000_000, LayerPlacement(centerX = 0.52f, scale = 1.08f)),
        )
        val main = Track(
            id = "main",
            kind = TrackKind.MAIN,
            clips = listOf(
                Clip("c1", "v1", startUs = 0, sourceStartUs = 1_000_000, sourceEndUs = 4_000_000),
                Clip("c2", "i1", startUs = 0, sourceStartUs = 0, sourceEndUs = 3_000_000, keyframes = zoom, transitionIn = Transition(TransitionKind.DISSOLVE, 400_000)),
            ),
        ).packed()
        val music = Track("a1", TrackKind.AUDIO, listOf(Clip("m", "m1", startUs = 0, sourceStartUs = 0, sourceEndUs = 5_600_000, volume = 0.35f, fadeOutUs = 1_500_000)))
        val title = Track("x1", TrackKind.TEXT, texts = listOf(TextClip("t1", startUs = 300_000, durationUs = 2_500_000, text = "Summer")))
        val generated = ProjectDocument(
            id = "draft",
            name = "Summer",
            type = ProjectType.VIDEO,
            canvas = Canvas(AspectRatio.Portrait9x16, ResolutionPreset.P1080, frameRate = 30),
            assets = listOf(video, photo, song),
            timeline = Timeline(listOf(main, music, title)),
            createdAtMillis = 5,
            updatedAtMillis = 5,
        )

        val id = repository.createProject(generated)

        assertNotEquals("draft", id)
        val stored = repository.document(id)
        assertEquals(generated.copy(id = id, createdAtMillis = now, updatedAtMillis = now), stored)
        assertEquals(400_000L, stored.timeline.mainTrack!!.clips[1].transitionIn?.durationUs)
        val summary = repository.observeProjects().first().single()
        assertEquals(id, summary.id)
        assertEquals("Summer", summary.name)
        assertEquals(2, summary.clipCount)
        assertEquals(listOf("created"), repository.history(id).map { it.reason })
    }

    @Test
    fun rename_updatesIndexAndDocument() = runTest {
        val repository = repository()
        val id = repository.createProject(ProjectType.VIDEO, listOf(testVideo("v1")), settings)

        repository.rename(id, "  Bali  ")

        assertEquals("Bali", repository.observeSummary(id).first()?.name)
        assertEquals("Bali", (store.read(id) as DocumentReadResult.Ok).document.name)
    }

    @Test
    fun duplicate_makesANamedCopyWithTheSameClips() = runTest {
        val repository = repository()
        val id = repository.createProject(ProjectType.VIDEO, listOf(testVideo("v1"), testVideo("v2")), settings)
        repository.rename(id, "Trip")

        val copyId = repository.duplicate(id)

        assertNotEquals(id, copyId)
        val copy = (store.read(copyId) as DocumentReadResult.Ok).document
        val original = (store.read(id) as DocumentReadResult.Ok).document
        assertEquals("Trip (copy)", copy.name)
        assertEquals(copyId, copy.id)
        assertEquals(original.timeline, copy.timeline)
        assertEquals(2, repository.observeProjects().first().size)
    }

    @Test
    fun trash_restore_andPurgeAfterThirtyDays() = runTest {
        val repository = repository()
        val day = 24L * 60 * 60 * 1_000
        val old = repository.createProject(ProjectType.VIDEO, listOf(testVideo("v1")), settings)
        val recent = repository.createProject(ProjectType.VIDEO, listOf(testVideo("v2")), settings)
        val kept = repository.createProject(ProjectType.VIDEO, listOf(testVideo("v3")), settings)

        repository.moveToTrash(old)
        now += 2 * day
        repository.moveToTrash(recent)
        repository.moveToTrash(kept)
        repository.restoreFromTrash(kept)
        assertEquals(setOf(old, recent), repository.observeTrash().first().map { it.id }.toSet())

        now += 29 * day
        val purged = repository.purgeTrash()

        assertEquals(1, purged)
        assertEquals(listOf(recent), repository.observeTrash().first().map { it.id })
        assertEquals(listOf(kept), repository.observeProjects().first().map { it.id })
        assertEquals(false, store.projectDir(old).exists())
    }

    @Test
    fun exportThenImport_createsANewProjectWithTheSameContent() = runTest {
        val repository = repository()
        val id = repository.createProject(ProjectType.VIDEO, listOf(testVideo("v1")), settings)
        val out = ByteArrayOutputStream()

        repository.exportTo(id, out)
        val importedId = repository.importFrom(ByteArrayInputStream(out.toByteArray()))

        assertNotEquals(id, importedId)
        val imported = (store.read(importedId) as DocumentReadResult.Ok).document
        val original = (store.read(id) as DocumentReadResult.Ok).document
        assertEquals(original.timeline, imported.timeline)
        assertEquals(original.assets, imported.assets)
        assertEquals(2, repository.observeProjects().first().size)
    }

    @Test
    fun openSession_onAMissingProject_fails() = runTest {
        val repository = repository()

        assertFailsWith<ProjectUnavailableException> { repository.openSession("ghost", backgroundScope) }
    }

    @Test
    fun session_savesUpdateTheIndex() = runTest {
        val repository = repository()
        val id = repository.createProject(ProjectType.VIDEO, listOf(testVideo("v1")), settings)
        val session = repository.openSession(id, backgroundScope)

        session.edit { doc -> doc.copy(name = "Edited") }
        session.flush()

        assertEquals("Edited", repository.observeSummary(id).first()?.name)
        assertIs<DocumentReadResult.Ok>(store.read(id))
    }

    @Test
    fun documentPrefersTheOpenSession() = runTest {
        val repository = repository()
        val id = repository.createProject(ProjectType.VIDEO, listOf(testVideo("v1")), settings, name = "Trip")
        assertEquals("Trip", repository.document(id).name)

        val session = repository.openSession(id, backgroundScope)
        session.edit { doc -> doc.copy(name = "Edited") }

        // The open session's edits count before they are written.
        assertEquals("Edited", repository.document(id).name)
        session.close()
        session.awaitClosed()
        assertNull(repository.activeSession(id))
        assertEquals("Edited", repository.document(id).name)
        assertFailsWith<ProjectUnavailableException> { repository.document("missing") }
    }

    @Test
    fun photoProject_keepsThePhotoWithoutATimeline() = runTest {
        val repository = repository()

        val id = repository.createProject(ProjectType.PHOTO, listOf(testImage("i1")), settings)

        val doc = (store.read(id) as DocumentReadResult.Ok).document
        assertEquals(listOf("i1"), doc.assets.map { it.id })
        assertEquals(0, doc.clipCount)
        assertEquals(AspectRatio(3, 4), repository.observeSummary(id).first()?.aspectRatio)
    }

    @Test
    fun sweepSkipsAProjectOpenInASession() = runTest {
        now = 10 * MEDIA_SWEEP_MIN_AGE_MILLIS
        val repository = repository()
        val id = repository.createProject(ProjectType.VIDEO, listOf(testVideo("v1")), settings)
        repository.openSession(id, backgroundScope)
        val orphan = oldOrphanIn(id)

        assertEquals(0, repository.sweepMedia())
        assertTrue(orphan.isFile)
    }

    @Test
    fun sweepCleansAClosedProject() = runTest {
        now = 10 * MEDIA_SWEEP_MIN_AGE_MILLIS
        val repository = repository()
        val id = repository.createProject(ProjectType.VIDEO, listOf(testVideo("v1")), settings)
        val session = repository.openSession(id, backgroundScope)
        val orphan = oldOrphanIn(id)
        session.close()
        session.awaitClosed()

        assertEquals(1, repository.sweepMedia())
        assertFalse(orphan.exists())
    }

    @Test
    fun rebuildIndexAddsARowForAFolderWithoutOne() = runTest {
        val repository = repository()
        store.write(testDocument(id = "lost", name = "Found again"))
        val thumbnail = store.writeThumbnail("lost", byteArrayOf(1, 2, 3), version = 5)

        assertEquals(1, repository.rebuildIndex())
        val summary = repository.observeProjects().first().single()
        assertEquals("lost", summary.id)
        assertEquals("Found again", summary.name)
        assertEquals(thumbnail.absolutePath, summary.thumbnailPath)
    }

    @Test
    fun rebuildIndexUsesTheBackupWhenTheDocumentIsDamaged() = runTest {
        val repository = repository()
        store.write(testDocument(id = "lost", name = "Backup"))
        store.write(testDocument(id = "lost", name = "Current"))
        File(store.projectDir("lost"), "project.json").writeText("garbage")

        assertEquals(1, repository.rebuildIndex())
        assertEquals("Backup", repository.observeProjects().first().single().name)
    }

    @Test
    fun rebuildIndexSkipsAFolderWithoutAnyDocument() = runTest {
        val repository = repository()
        File(store.projectDir("empty"), "media").mkdirs()

        assertEquals(0, repository.rebuildIndex())
        assertTrue(repository.observeProjects().first().isEmpty())
    }

    @Test
    fun rebuildIndexNeverRemovesOrChangesRows() = runTest {
        val repository = repository()
        val id = repository.createProject(ProjectType.VIDEO, listOf(testVideo("v1")), settings)
        repository.moveToTrash(id)
        val before = db.projectDao().get(id)
        store.write(repository.document(id).copy(name = "Changed on disk"))

        assertEquals(0, repository.rebuildIndex())
        assertEquals(before, db.projectDao().get(id))
        assertEquals(listOf(id), repository.observeTrash().first().map { it.id })
        assertTrue(repository.observeProjects().first().isEmpty())
    }

    /** A recording no version of the project names, last written long ago. */
    private fun oldOrphanIn(id: String): File = File(store.projectDir(id), "media/rec-orphan.m4a").apply {
        parentFile!!.mkdirs()
        writeText("old")
        setLastModified(0)
    }
}
