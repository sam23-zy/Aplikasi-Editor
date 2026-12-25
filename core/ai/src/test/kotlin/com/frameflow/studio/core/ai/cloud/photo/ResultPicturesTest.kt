package com.frameflow.studio.core.ai.cloud.photo

import com.frameflow.studio.core.ai.cutout.GreyPng
import com.frameflow.studio.core.ai.testLocator
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.model.MediaKind
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ResultPicturesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var locator: MediaLocator
    private lateinit var results: File
    private lateinit var pictures: ResultPictures

    @Before
    fun setUp() {
        val root = folder.newFolder()
        locator = testLocator(root)
        results = File(root, "ai-results").apply { mkdirs() }
        var next = 0
        pictures = ResultPictures(locator, Clock { 42 }, { "id${++next}" }, Dispatchers.Unconfined)
    }

    /** core:ai's tests keep their own PNGs (core:testing depends on core:ai): a grey one is a PNG all the same. */
    private fun png(file: File, width: Int, height: Int) = file.apply { writeBytes(GreyPng.encode(width, height, ByteArray(width * height))) }

    @Test
    fun aResultMovesIntoTheProjectAsAPicture() = runTest {
        val file = png(File(results, "job1.png"), 64, 48)
        val size = file.length()

        val asset = pictures.adopt("p1", file, "erase")!!

        assertEquals("ff-project:erase-id1.png", asset.uri)
        assertEquals("id1", asset.id)
        assertEquals(MediaKind.IMAGE, asset.kind)
        assertEquals("image/png", asset.mimeType)
        assertEquals(64 to 48, asset.width to asset.height)
        assertEquals(0, asset.rotationDegrees)
        assertEquals(size, asset.sizeBytes)
        assertEquals(42L, asset.importedAtMillis)
        assertFalse(file.exists())
        assertTrue(File(locator.projectMediaDir("p1"), "erase-id1.png").exists())
    }

    @Test
    fun aFileThatIsNoPngIsNotAdopted() = runTest {
        val file = File(results, "x.png").apply { writeText("no") }

        assertNull(pictures.adopt("p1", file, "erase"))
        assertTrue(locator.projectMediaDir("p1").list().orEmpty().isEmpty())
    }

    @Test
    fun aMissingFileIsNotAdopted() = runTest {
        assertNull(pictures.adopt("p1", File(results, "gone.png"), "upscale"))
    }
}
