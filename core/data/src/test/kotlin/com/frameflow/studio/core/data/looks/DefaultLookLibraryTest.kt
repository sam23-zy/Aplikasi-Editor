package com.frameflow.studio.core.data.looks

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.data.files.ContentResolverDocumentStreams
import com.frameflow.studio.core.media.color.BuiltInLooks
import com.frameflow.studio.core.media.color.CubeLutParser
import com.frameflow.studio.core.media.color.InvalidLutException
import com.frameflow.studio.core.model.Adjustments
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.ColorPreset
import com.frameflow.studio.core.model.FilterChoice
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DefaultLookLibraryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val root: File by lazy { File(tmp.root, "looks") }
    private var now = 1_000L
    private var nextId = 0

    private fun TestScope.library(): DefaultLookLibrary {
        val io = UnconfinedTestDispatcher(testScheduler)
        return DefaultLookLibrary(
            root = root,
            streams = ContentResolverDocumentStreams(ApplicationProvider.getApplicationContext(), io),
            clock = Clock { now++ },
            ids = IdGenerator { "id${++nextId}" },
            io = io,
            scope = backgroundScope,
        )
    }

    private fun cube(name: String, text: String): String =
        Uri.fromFile(tmp.newFile(name).apply { writeText(text) }).toString()

    private fun identityCube(size: Int, title: String? = null): String = buildString {
        title?.let { appendLine("TITLE \"$it\"") }
        appendLine("LUT_3D_SIZE $size")
        for (b in 0 until size) for (g in 0 until size) for (r in 0 until size) {
            appendLine("${r / (size - 1f)} ${g / (size - 1f)} ${b / (size - 1f)}")
        }
    }

    @Test
    fun importLut_storesACopyAndListsIt() = runTest {
        val library = library()
        val result = library.importLut(cube("night.cube", identityCube(17)), "night.cube")

        val saved = assertIs<LutImport.Imported>(result).lut
        assertEquals(listOf(saved), library.luts.value)
        assertTrue(File(root, "luts/${saved.id}.cube").isFile, "a copy is kept")
        assertEquals(33, assertNotNull(library.lut(FilterChoice.lut(saved.id))).size)
    }

    @Test
    fun importLut_refusedFileLeavesNothing() = runTest {
        val library = library()
        val oneD = cube("line.cube", "LUT_1D_SIZE 2\n0 0 0\n1 1 1\n")

        assertEquals(LutImport.Refused(InvalidLutException.Reason.NOT_3D), library.importLut(oneD, "line.cube"))
        assertEquals(emptyList(), library.luts.value)
        assertTrue(File(root, "luts").listFiles().isNullOrEmpty(), "nothing stored")
    }

    @Test
    fun importLut_aFileOverTheLimitIsRefusedUnread_andOneAtItIsRead() = runTest {
        val library = library()
        val table = identityCube(2)
        // Comment lines fill the file up to the limit; the parser skips them.
        fun padded(total: Int) = table + "#".repeat(total - table.length - 1) + "\n"

        val over = cube("big.cube", padded(CubeLutParser.MAX_BYTES + 1))
        assertEquals(LutImport.Refused(InvalidLutException.Reason.TOO_LARGE), library.importLut(over, "big.cube"))
        val atLimit = cube("full.cube", padded(CubeLutParser.MAX_BYTES))
        assertIs<LutImport.Imported>(library.importLut(atLimit, "full.cube"))
    }

    @Test
    fun importLut_unreadableFileSaysSo() = runTest {
        val library = library()

        assertEquals(LutImport.Unreadable, library.importLut(Uri.fromFile(File(tmp.root, "gone.cube")).toString(), "gone.cube"))
    }

    @Test
    fun importLut_stopsAtFifty() = runTest {
        val library = library()
        val small = cube("small.cube", identityCube(2))
        repeat(LookLibrary.MAX_LUTS) { assertIs<LutImport.Imported>(library.importLut(small, "small.cube"), "import ${it + 1}") }

        assertEquals(LutImport.Full, library.importLut(small, "small.cube"))
        assertEquals(LookLibrary.MAX_LUTS, library.luts.value.size)
    }

    @Test
    fun importLut_namesFromTitleThenFile() = runTest {
        val library = library()

        val titled = assertIs<LutImport.Imported>(library.importLut(cube("a.cube", identityCube(2, title = "Teal night")), "a.cube")).lut
        val untitled = assertIs<LutImport.Imported>(library.importLut(cube("b.cube", identityCube(2)), "warm-grade.cube")).lut
        val long = assertIs<LutImport.Imported>(library.importLut(cube("c.cube", identityCube(2, title = "x".repeat(60))), "c.cube")).lut

        assertEquals("Teal night", titled.name)
        assertEquals("warm-grade", untitled.name)
        assertEquals(LookLibrary.MAX_NAME, long.name.length)
        assertEquals(listOf(long.id, untitled.id, titled.id), library.luts.value.map { it.id }, "newest first")
    }

    @Test
    fun renameLut_changesTheName() = runTest {
        val library = library()
        val saved = assertIs<LutImport.Imported>(library.importLut(cube("a.cube", identityCube(2)), "a.cube")).lut

        library.renameLut(saved.id, "  Moody  ")
        assertEquals("Moody", library.luts.value.single().name)
        library.renameLut(saved.id, "   ")
        assertEquals("Moody", library.luts.value.single().name, "a blank name changes nothing")
    }

    @Test
    fun deleteLut_removesTheFile_andLutBecomesNull() = runTest {
        val library = library()
        val saved = assertIs<LutImport.Imported>(library.importLut(cube("a.cube", identityCube(2)), "a.cube")).lut
        assertNotNull(library.lut(FilterChoice.lut(saved.id)))

        library.deleteLut(saved.id)

        assertEquals(emptyList(), library.luts.value)
        assertTrue(!File(root, "luts/${saved.id}.cube").exists())
        assertNull(library.lut(FilterChoice.lut(saved.id)))
    }

    @Test
    fun lut_missingImportedLutIsNull() = runTest {
        val library = library()
        val saved = assertIs<LutImport.Imported>(library.importLut(cube("a.cube", identityCube(2)), "a.cube")).lut

        assertNull(library.lut(FilterChoice.lut("never")))
        File(root, "luts/${saved.id}.cube").delete()
        assertNull(library().lut(FilterChoice.lut(saved.id)), "the file went away before it was read")
    }

    @Test
    fun warm_readsAStoredTableBeforeItIsAskedFor() = runTest {
        val first = library()
        val saved = assertIs<LutImport.Imported>(first.importLut(cube("a.cube", identityCube(5)), "a.cube")).lut
        val second = library()
        second.warm(listOf(FilterChoice.lut(saved.id), FilterChoice.builtin("film")))

        File(root, "luts/${saved.id}.cube").delete()

        assertEquals(33, assertNotNull(second.lut(FilterChoice.lut(saved.id)), "kept from the warm-up").size)
    }

    @Test
    fun lut_idsThatAreNotNamesAreRefused() = runTest {
        val library = library()
        File(root, "secret.cube").apply {
            parentFile!!.mkdirs()
            writeText(identityCube(2))
        }

        assertNull(library.lut(FilterChoice("lut:../secret", 1f)))
    }

    @Test
    fun presets_saveRenameDeleteAndCap() = runTest {
        val library = library()
        val grade = ColorGrade(adjustments = Adjustments(contrast = 0.3f), filter = FilterChoice.builtin("film", 0.6f))

        val warm = assertNotNull(library.savePreset("Warm", grade))
        assertEquals(ColorPreset(warm.id, "Warm", grade, warm.savedAtMillis), warm)
        assertEquals(listOf(warm), library.presets.value)

        library.renamePreset(warm.id, "Sunset")
        assertEquals("Sunset", library.presets.value.single().name)
        library.deletePreset(warm.id)
        assertEquals(emptyList(), library.presets.value)

        repeat(LookLibrary.MAX_PRESETS) { assertNotNull(library.savePreset("P$it", grade)) }
        assertNull(library.savePreset("One too many", grade))
        assertNull(library.savePreset("Broken", ColorGrade(adjustments = Adjustments(exposure = 5f))), "an invalid grade is not saved")
        assertEquals("P99", library.presets.value.first().name, "newest first")
    }

    @Test
    fun libraryOutlivesTheInstance() = runTest {
        val first = library()
        val lut = assertIs<LutImport.Imported>(first.importLut(cube("a.cube", identityCube(2, title = "Kept")), "a.cube")).lut
        val preset = assertNotNull(first.savePreset("Kept too", ColorGrade(adjustments = Adjustments(saturation = 0.2f))))

        val second = library()

        assertEquals(listOf(lut), second.luts.value)
        assertEquals(listOf(preset), second.presets.value)
        assertNotNull(second.lut(FilterChoice.lut(lut.id)))
    }

    @Test
    fun damagedIndexStartsEmpty() = runTest {
        File(root, "library.json").apply {
            parentFile!!.mkdirs()
            writeText("{ this is not json")
        }

        val library = library()

        assertEquals(emptyList(), library.luts.value)
        assertEquals(emptyList(), library.presets.value)
        assertIs<LutImport.Imported>(library.importLut(cube("a.cube", identityCube(2)), "a.cube"), "and it still works")
    }

    @Test
    fun builtinLooksResolve() = runTest {
        val library = library()

        assertSame(BuiltInLooks.lut("mono"), library.lut(FilterChoice.builtin("mono")))
        assertNull(library.lut(FilterChoice.builtin("no-such-look")))
    }
}
