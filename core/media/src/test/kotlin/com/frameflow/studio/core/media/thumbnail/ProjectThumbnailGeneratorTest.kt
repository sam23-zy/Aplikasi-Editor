package com.frameflow.studio.core.media.thumbnail

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowMediaMetadataRetriever
import org.robolectric.shadows.util.DataSource

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProjectThumbnailGeneratorTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val generator = AndroidProjectThumbnailGenerator(context, Dispatchers.Unconfined)

    @Test
    fun sidewaysPhotoGivesAnUprightThumbnailWithinTheRequestedSize() = runTest {
        val file = folder.newFile("photo.jpg")
        file.outputStream().use { Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        val photo = asset(MediaKind.IMAGE, Uri.fromFile(file), width = 400, height = 200, rotation = 90)

        val jpeg = generator.generate(photo, atUs = 0, maxSizePx = 100)!!

        val bitmap = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)
        assertEquals(50, bitmap.width)
        assertEquals(100, bitmap.height)
    }

    @Test
    fun videoThumbnailIsTheFrameAtTheRequestedTime() = runTest {
        val uri = Uri.parse("content://media/external/video/media/9")
        val frame = Bitmap.createBitmap(100, 56, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        ShadowMediaMetadataRetriever.addScaledFrame(DataSource.toDataSource(context, uri), 2_000_000, 100, 100, frame)

        val jpeg = generator.generate(asset(MediaKind.VIDEO, uri, 1920, 1080), atUs = 2_000_000, maxSizePx = 100)!!

        val bitmap = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)
        assertEquals(100, bitmap.width)
        assertEquals(56, bitmap.height)
    }

    @Test
    fun unreadableMediaGivesNoThumbnail() = runTest {
        val missing = Uri.fromFile(folder.root.resolve("gone.jpg"))

        assertNull(generator.generate(asset(MediaKind.IMAGE, missing, 10, 10), atUs = 0, maxSizePx = 100))
    }

    private fun asset(kind: MediaKind, uri: Uri, width: Int, height: Int, rotation: Int = 0) = MediaAsset(
        id = "a",
        uri = uri.toString(),
        kind = kind,
        displayName = "a",
        width = width,
        height = height,
        rotationDegrees = rotation,
    )
}
