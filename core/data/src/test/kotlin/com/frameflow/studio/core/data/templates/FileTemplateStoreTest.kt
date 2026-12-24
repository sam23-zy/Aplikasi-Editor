package com.frameflow.studio.core.data.templates

import com.frameflow.studio.core.autoedit.template.TemplateLibrary
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.media.files.MediaDirectories
import com.frameflow.studio.core.model.Template
import com.frameflow.studio.core.model.TemplateCodec
import java.io.File
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileTemplateStoreTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val root: File by lazy { File(tmp.root, "templates") }
    private var now = 1_000L

    private fun TestScope.store(): FileTemplateStore {
        val dirs = File(tmp.root, "media").let { media ->
            MediaDirectories(
                projects = File(media, "projects"),
                sounds = File(media, "sounds"),
                fonts = File(media, "fonts"),
                waveforms = File(media, "waveforms"),
                analysis = File(media, "analysis"),
                music = File(media, "music"),
                art = File(media, "art"),
                templates = root,
                placeholders = File(media, "placeholders"),
            )
        }
        return FileTemplateStore(dirs, UnconfinedTestDispatcher(testScheduler), Clock { now++ })
    }

    private fun mine(n: Int, name: String = "Mine $n"): Template = TemplateLibrary.all[n % TemplateLibrary.all.size].copy(id = "mine-$n", name = name, category = null)

    private fun poster(bytes: ByteArray = byteArrayOf(1, 2, 3, 4)): File = tmp.newFile().apply { writeBytes(bytes) }

    private suspend fun FileTemplateStore.list() = saved.first()

    @Test
    fun savedTemplatesAreListedNewestFirst() = runTest {
        val store = store()
        assertEquals(emptyList(), store.list())

        listOf(1, 2, 3).forEach { assertEquals(TemplateSave.Saved("mine-$it"), store.save(mine(it), poster = null)) }

        val saved = store.list()
        assertEquals(listOf("mine-3", "mine-2", "mine-1"), saved.map { it.template.id })
        assertEquals(listOf(1_002L, 1_001L, 1_000L), saved.map { it.savedAtMillis })
        assertEquals(mine(2), saved[1].template)
        assertNull(saved[1].poster)
    }

    @Test
    fun savingAgainReplacesAndMovesItFirst() = runTest {
        val store = store()
        store.save(mine(1), poster = null)
        store.save(mine(2), poster = null)

        store.save(mine(1, name = "Again"), poster = null)

        assertEquals(listOf("Again", "Mine 2"), store.list().map { it.template.name })
        assertEquals(listOf("mine-1.json", "mine-2.json"), root.list()!!.sorted())
    }

    @Test
    fun savingKeepsACopyOfThePoster() = runTest {
        val store = store()
        val picture = poster(byteArrayOf(9, 8, 7))

        store.save(mine(1), picture)
        picture.delete()

        val copy = assertNotNull(store.list().single().poster)
        assertEquals(File(root, "mine-1.poster"), copy)
        assertContentEquals(byteArrayOf(9, 8, 7), copy.readBytes())
    }

    @Test
    fun aPosterThatIsGoneIsLeftOut() = runTest {
        val store = store()

        assertEquals(TemplateSave.Saved("mine-1"), store.save(mine(1), File(tmp.root, "missing.jpg")))

        assertNull(store.list().single().poster)
        assertFalse(File(root, "mine-1.poster").exists())
    }

    @Test
    fun aHundredIsTheLimit() = runTest {
        val store = store()
        repeat(TemplateStore.MAX_TEMPLATES) { assertIs<TemplateSave.Saved>(store.save(mine(it), poster = null)) }

        assertEquals(TemplateSave.Full, store.save(mine(TemplateStore.MAX_TEMPLATES), poster = null))
        // Saving one that is there again replaces it.
        assertEquals(TemplateSave.Saved("mine-5"), store.save(mine(5, name = "Five"), poster = null))
        assertEquals(TemplateStore.MAX_TEMPLATES, store.list().size)
        assertEquals(TemplateStore.MAX_TEMPLATES, root.list()!!.count { it.endsWith(".json") })
    }

    @Test
    fun aTemplateThatIsNotValidIsRefused() = runTest {
        val store = store()

        assertEquals(TemplateSave.Failed, store.save(mine(1).copy(slots = emptyList()), poster = null))

        assertEquals(emptyList(), store.list())
    }

    @Test
    fun aWriteThatFailsSaysSo() = runTest {
        // A file where the folder should be: nothing can be written.
        root.parentFile!!.mkdirs()
        root.writeText("in the way")
        val store = store()

        assertEquals(TemplateSave.Failed, store.save(mine(1), poster()))

        assertEquals(emptyList(), store.list())
    }

    @Test
    fun renameChangesOnlyTheName() = runTest {
        val store = store()
        store.save(mine(1), poster(byteArrayOf(5)))
        store.save(mine(2), poster = null)
        val before = store.list()

        assertTrue(store.rename("mine-1", "  Our trip  "))

        val after = store.list()
        assertEquals(listOf("mine-2", "mine-1"), after.map { it.template.id })
        assertEquals(mine(1).copy(name = "Our trip"), after[1].template)
        assertEquals(before[1].savedAtMillis, after[1].savedAtMillis)
        assertContentEquals(byteArrayOf(5), after[1].poster!!.readBytes())
        assertEquals(after, store().list())
    }

    @Test
    fun renameRefusesABlankName() = runTest {
        val store = store()
        store.save(mine(1), poster = null)

        assertFalse(store.rename("mine-1", "   "))
        assertFalse(store.rename("mine-1", "x".repeat(Template.MAX_NAME + 1)))
        assertFalse(store.rename("mine-9", "Nine"))
        assertTrue(store.rename("mine-1", "x".repeat(Template.MAX_NAME)))

        assertEquals(listOf("x".repeat(Template.MAX_NAME)), store.list().map { it.template.name })
    }

    @Test
    fun deleteRemovesBothFiles() = runTest {
        val store = store()
        store.save(mine(1), poster())
        store.save(mine(2), poster())

        store.delete("mine-1")
        store.delete("mine-9")

        assertEquals(listOf("mine-2"), store.list().map { it.template.id })
        assertEquals(listOf("mine-2.json", "mine-2.poster"), root.list()!!.sorted())
    }

    @Test
    fun brokenFilesAreSkipped() = runTest {
        root.mkdirs()
        File(root, "broken.json").writeText("{not json")
        File(root, "empty.json").writeText("""{"savedAtMillis":5,"template":${TemplateCodec.encode(mine(4).copy(id = "empty", slots = emptyList()))}}""")
        File(root, "newer.json").writeText("""{"savedAtMillis":6,"template":{"version":99,"id":"newer"}}""")
        File(root, "other-name.json").writeText("""{"savedAtMillis":7,"template":${TemplateCodec.encode(mine(7))}}""")
        File(root, "mine-8.json").writeText("""{"savedAtMillis":8,"template":${TemplateCodec.encode(mine(8))},"addedLater":true}""")
        File(root, "mine-9.json.tmp").writeText("half")
        val store = store()

        assertEquals(listOf("mine-8"), store.list().map { it.template.id })
        assertEquals(8L, store.list().single().savedAtMillis)
        assertEquals(listOf("broken.json", "empty.json", "mine-8.json", "mine-9.json.tmp", "newer.json", "other-name.json"), root.list()!!.sorted())
    }

    @Test
    fun templatesSurviveANewStore() = runTest {
        val first = store()
        first.save(mine(1), poster(byteArrayOf(3)))
        first.save(mine(2), poster = null)

        val again = store().list()

        assertEquals(first.list(), again)
        assertEquals(listOf(mine(2), mine(1)), again.map { it.template })
        assertContentEquals(byteArrayOf(3), again[1].poster!!.readBytes())
        assertTrue(root.list()!!.none { it.endsWith(".tmp") })
    }
}
