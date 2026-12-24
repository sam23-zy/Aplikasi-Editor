package com.frameflow.studio.core.data.fonts

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.data.files.ContentResolverDocumentStreams
import com.frameflow.studio.core.media.text.BuiltinFonts
import com.frameflow.studio.core.media.text.SystemFonts
import com.frameflow.studio.core.media.text.typefaceOrSans
import com.frameflow.studio.core.model.TextStyle
import java.io.File
import java.io.RandomAccessFile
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
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DefaultFontLibraryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val root: File by lazy { File(tmp.root, "fonts") }
    private var now = 1_000L
    private var nextId = 0

    private fun TestScope.library(): DefaultFontLibrary {
        val io = UnconfinedTestDispatcher(testScheduler)
        return DefaultFontLibrary(
            root = root,
            streams = ContentResolverDocumentStreams(ApplicationProvider.getApplicationContext(), io),
            clock = Clock { now++ },
            ids = IdGenerator { "id${++nextId}" },
            io = io,
            scope = backgroundScope,
            builtins = BuiltinFonts(ApplicationProvider.getApplicationContext()),
        )
    }

    /** The test font (tools/fonts/make_test_font.py): one square glyph for "A". */
    private val fontBytes: ByteArray by lazy {
        checkNotNull(javaClass.getResourceAsStream("/font-fixtures/frameflow-test.ttf")).use { it.readBytes() }
    }

    private fun testFont(name: String = "Square.ttf"): String =
        Uri.fromFile(File(tmp.newFolder(), name).apply { writeBytes(fontBytes) }).toString()

    private fun fontFiles(): List<String> = root.list()?.filter { it != "library.json" }?.sorted().orEmpty()

    @Test
    fun builtinFontsResolveThroughTheLibrary() = runTest {
        val library = library()

        assertNotNull(library.typeface(TextStyle.builtin("bebas")))
        assertNotNull(library.typeface(TextStyle.builtin("monoton")))
        assertNull(library.typeface(TextStyle.builtin("nothing")))
    }

    @Test
    fun importsAFontAndListsIt() = runTest {
        val library = library()

        val font = assertIs<FontImport.Imported>(library.import(testFont("My Square.ttf"), "My Square.ttf")).font

        assertEquals(UserFont(id = "id1", name = "My Square", addedAtMillis = font.addedAtMillis), font)
        assertEquals(listOf(font), library.fonts.value)
        assertEquals(listOf("id1.ttf"), fontFiles())
        assertNotNull(library.typeface(TextStyle.font("id1")))
        // Kept for the next launch.
        assertEquals(listOf(font), library().also { it.warm(emptyList()) }.fonts.value)
    }

    @Test
    fun refusesAFileThatIsNotAFont() = runTest {
        val library = library()
        val text = Uri.fromFile(tmp.newFile("notes.ttf").apply { writeText("These are not glyphs.") }).toString()

        assertEquals(FontImport.NotAFont, library.import(text, "notes.ttf"))
        assertEquals(emptyList(), library.fonts.value)
        assertEquals(emptyList(), fontFiles())
    }

    @Test
    fun refusesFilesOverThirtyMegabytes() = runTest {
        val library = library()
        // A real font's start, so only its size is wrong.
        val large = tmp.newFile("large.ttf").apply { writeBytes(fontBytes) }
        RandomAccessFile(large, "rw").use { it.setLength(FontLibrary.MAX_BYTES + 1L) }

        assertEquals(FontImport.TooLarge, library.import(Uri.fromFile(large).toString(), "large.ttf"))
        assertEquals(emptyList(), fontFiles())
    }

    @Test
    fun unreadableFilesSaySo() = runTest {
        val library = library()

        assertEquals(FontImport.Unreadable, library.import(Uri.fromFile(File(tmp.root, "gone.ttf")).toString(), "gone.ttf"))
    }

    @Test
    fun isFullAtFifty() = runTest {
        val library = library()
        val font = testFont()
        repeat(FontLibrary.MAX_FONTS) { assertIs<FontImport.Imported>(library.import(font, "Square $it.ttf")) }

        assertEquals(FontImport.Full, library.import(font, "One more.ttf"))
        assertEquals(FontLibrary.MAX_FONTS, library.fonts.value.size)
        assertEquals(FontLibrary.MAX_FONTS, fontFiles().size)
    }

    @Test
    fun deleteRemovesTheFile() = runTest {
        val library = library()
        val font = assertIs<FontImport.Imported>(library.import(testFont(), "Square.ttf")).font

        library.delete(font.id)

        assertEquals(emptyList(), library.fonts.value)
        assertEquals(emptyList(), fontFiles())
        assertNull(library.typeface(TextStyle.font(font.id)))
    }

    @Test
    fun missingFontFallsBackToSans() = runTest {
        val library = library()

        assertNull(library.typeface(TextStyle.font("missing")))
        assertSame(SystemFonts.typeface(TextStyle.SANS), library.typefaceOrSans(TextStyle.font("missing")))
        assertTrue(TextStyle.SYSTEM_FONTS.all { library.typeface("system:$it") != null }, "every system style resolves")
    }
}
