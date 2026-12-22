package com.frameflow.studio.core.media.export

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExportSpaceTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()

    /** A volume with [usable] bytes free and [allocatable] once cached files are cleared. */
    private class FakeSpace(val usable: Long, val allocatable: Long, val clears: Boolean = true) : StorageSpace {
        val allocated = mutableListOf<Long>()

        override fun usable(dir: File) = usable

        override fun allocatable(dir: File) = allocatable

        override fun allocate(dir: File, bytes: Long): Boolean {
            allocated += bytes
            return clears
        }
    }

    @Test
    fun roomIsTwiceTheFileAndFiftyMegabytesMore() {
        assertEquals(50L * 1024 * 1024, ExportSpace.needed(0))
        assertEquals(2_000_000_000L + 50L * 1024 * 1024, ExportSpace.needed(1_000_000_000))
    }

    @Test
    fun freeSpaceIsEnough_withoutClearingAnything() {
        val space = FakeSpace(usable = ExportSpace.needed(1_000), allocatable = 0)

        assertTrue(ExportSpace.hasRoomFor(space, folder.root, 1_000))
        assertEquals(emptyList(), space.allocated)
    }

    @Test
    fun whenFreeSpaceIsShort_theSystemIsAskedToClearCachedFiles() {
        val needed = ExportSpace.needed(1_000_000)
        val space = FakeSpace(usable = needed - 1, allocatable = needed)

        assertTrue(ExportSpace.hasRoomFor(space, folder.root, 1_000_000))
        assertEquals(listOf(needed), space.allocated)
    }

    @Test
    fun whenEvenClearingCacheIsNotEnough_thereIsNoRoom() {
        val needed = ExportSpace.needed(1_000_000)
        val space = FakeSpace(usable = 0, allocatable = needed - 1)

        assertFalse(ExportSpace.hasRoomFor(space, folder.root, 1_000_000))
        assertEquals(emptyList(), space.allocated)
    }

    @Test
    fun whenTheSystemCannotClearTheCache_thereIsNoRoom() {
        val needed = ExportSpace.needed(1_000_000)

        assertFalse(ExportSpace.hasRoomFor(FakeSpace(usable = 0, allocatable = needed, clears = false), folder.root, 1_000_000))
    }

    @Test
    fun aFolderNotMadeYetIsMeasuredOnItsVolume() {
        val space = FakeSpace(usable = ExportSpace.needed(10), allocatable = 0)

        assertTrue(ExportSpace.hasRoomFor(space, File(folder.root, "not/made/yet"), 10))
    }

    @Test
    fun theDevicesOwnStorageIsAsked() {
        assertTrue(ExportSpace.hasRoomFor(context, folder.root, 1_000))
    }

    @Test
    fun exportsRenderIntoAppStorageThatIsEmptiedWhenAnExportStarts() {
        val dir = ExportSpace.exportDir(context)
        File(dir, "left-over.mp4").writeText("partial")
        File(dir, "old").mkdirs()
        File(dir, "old/frame.jpg").writeText("x")
        val again = ExportSpace.exportDir(context)

        assertEquals(File(context.noBackupFilesDir, "export"), dir)
        assertEquals(dir, again)
        assertTrue(again.isDirectory)
        assertEquals(emptyList(), again.listFiles()!!.toList())
    }
}
