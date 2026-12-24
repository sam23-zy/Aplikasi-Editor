package com.frameflow.studio.core.media.art

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.media.files.MediaDirectories
import com.frameflow.studio.core.model.ArtSize
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.OwnedMedia
import com.frameflow.studio.core.model.ShapeKind
import com.frameflow.studio.core.model.ShapeSpec
import java.io.File
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ArtLibraryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val dirs by lazy {
        val root = folder.root
        MediaDirectories(
            File(root, "projects"), File(root, "sounds"), File(root, "fonts"), File(root, "waveforms"), File(root, "analysis"),
            File(root, "music"), File(root, "assets"), File(root, "templates"), File(root, "placeholders"),
        )
    }
    private val library by lazy { ArtLibrary(dirs, Dispatchers.Unconfined) }
    private val star = OwnedMedia.shapeUri(ShapeSpec(ShapeKind.STAR, 0xFFFFCC00.toInt(), filled = true))

    @Test
    fun ensureWritesAPngOnce() = runTest {
        val file = library.ensure(star)

        assertEquals(File(dirs.art, "shape-star-ffffcc00-fill-v${ArtFiles.VERSION}.png"), file)
        val decoded = assertNotNull(BitmapFactory.decodeFile(file.path))
        assertEquals(1024, decoded.width)
        file.setLastModified(1_000_000)
        assertEquals(file, library.ensure(star))
        assertEquals(1_000_000, file.lastModified(), "a stored picture is not drawn again")
        assertTrue(dirs.art.listFiles()!!.none { it.name.endsWith(".tmp") })
    }

    @Test
    fun aMissingFileIsDrawnAgain() = runTest {
        val file = library.ensure(star)
        file.delete()

        assertTrue(library.ensure(star).length() > 0)
    }

    @Test
    fun anEmptyFileIsDrawnAgain() = runTest {
        val file = ArtFiles.file(dirs.art, star).apply { parentFile!!.mkdirs(); writeBytes(ByteArray(0)) }

        assertTrue(library.ensure(star).length() > 0)
        assertEquals(file, library.ensure(star))
    }

    @Test
    fun unknownArtIsRefused() = runTest {
        assertFailsWith<IllegalArgumentException> { library.ensure("ff-frame:nothing-1080x1920") }
        assertFailsWith<IllegalArgumentException> { library.ensure("content://media/external/images/media/1") }
    }

    @Test
    fun artThatCannotBeStoredSaysSo() = runTest {
        dirs.art.parentFile!!.mkdirs()
        dirs.art.writeText("a file where the folder should be")

        assertFailsWith<IOException> { library.ensure(star) }
    }

    @Test
    fun assetDescribesThePicture() {
        val asset = assertNotNull(library.asset(star, "Star", nowMillis = 42))

        assertEquals("art-shape-star-ffffcc00-fill", asset.id)
        assertEquals(star, asset.uri)
        assertEquals(MediaKind.IMAGE, asset.kind)
        assertEquals("image/png", asset.mimeType)
        assertEquals(1024, asset.width)
        assertEquals(1024, asset.height)
        assertEquals(42, asset.importedAtMillis)
        val card = assertNotNull(library.asset("ff-bg:snow-1080x1920", "Snow", 42))
        assertEquals("art-bg-snow-1080x1920", card.id)
        assertEquals(1080, card.width)
        assertEquals(1920, card.height)
        assertNull(library.asset("ff-frame:nothing-1080x1920", "?", 42))
    }

    @Test
    fun placeholdersLiveInTheCache() = runTest {
        val placeholder = library.placeholder(slot = 2, size = ArtSize(270, 480), nowMillis = 42)

        val file = File(assertNotNull(Uri.parse(placeholder.uri).path))
        assertEquals(dirs.placeholders, file.parentFile)
        assertTrue(file.length() > 0)
        assertEquals(MediaKind.IMAGE, placeholder.kind)
        assertEquals(270, placeholder.width)
        assertEquals(480, placeholder.height)
        assertEquals(placeholder, library.placeholder(slot = 2, size = ArtSize(270, 480), nowMillis = 42), "made once")
        assertTrue(placeholder.id != library.placeholder(slot = 3, size = ArtSize(270, 480), nowMillis = 42).id)
    }
}
