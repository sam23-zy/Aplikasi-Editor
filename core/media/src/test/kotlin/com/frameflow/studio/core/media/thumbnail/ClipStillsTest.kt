package com.frameflow.studio.core.media.thumbnail

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.CropRect
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import java.io.File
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
class ClipStillsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val stills = AndroidClipStillSource(context, Dispatchers.Unconfined)
    private val videoUri = Uri.parse("content://media/external/video/media/7")
    private val video = MediaAsset("v1", videoUri.toString(), MediaKind.VIDEO, "clip.mp4", durationUs = 5_000_000, width = 200, height = 100)

    /** 200×100: red on the left half, blue on the right. */
    private fun halves(): Bitmap = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888).apply {
        Canvas(this).apply {
            drawRect(0f, 0f, 100f, 100f, Paint().apply { color = Color.RED })
            drawRect(100f, 0f, 200f, 100f, Paint().apply { color = Color.BLUE })
        }
    }

    @Test
    fun videoStillIsTheFrameAtTheTimeAsked_fittedToTheSide() = runTest {
        ShadowMediaMetadataRetriever.addScaledFrame(DataSource.toDataSource(context, videoUri), 1_000_000, 96, 96, halves())

        val still = checkNotNull(stills.still(video, ClipTransform(), sourceUs = 1_000_000, maxSidePx = 96))

        assertEquals(96 to 48, still.width to still.height)
        assertEquals(Color.RED, still.getPixel(10, 24))
        assertEquals(Color.BLUE, still.getPixel(86, 24))
    }

    @Test
    fun photoStillStandsUprightAndShowsItsCrop() = runTest {
        val file = folder.newFile("halves.png")
        file.outputStream().use { halves().compress(Bitmap.CompressFormat.PNG, 100, it) }
        // Stored sideways: turned a quarter clockwise, the red left half ends up on top.
        val photo = MediaAsset("i1", Uri.fromFile(file).toString(), MediaKind.IMAGE, "halves.png", width = 200, height = 100, rotationDegrees = 90)

        val upright = checkNotNull(stills.still(photo, ClipTransform(), sourceUs = 0, maxSidePx = 96))
        assertEquals(48 to 96, upright.width to upright.height)
        assertEquals(Color.RED, upright.getPixel(24, 10))
        assertEquals(Color.BLUE, upright.getPixel(24, 86))

        val topHalf = checkNotNull(stills.still(photo, ClipTransform(crop = CropRect(0f, 0f, 1f, 0.5f)), sourceUs = 0, maxSidePx = 96))
        assertEquals(Color.RED, topHalf.getPixel(topHalf.width / 2, topHalf.height - 4))
    }

    @Test
    fun mediaThatCannotBeReadHasNoStill() = runTest {
        val gone = MediaAsset("i2", Uri.fromFile(File(folder.root, "gone.png")).toString(), MediaKind.IMAGE, "gone.png", width = 200, height = 100)

        assertNull(stills.still(gone, ClipTransform(), sourceUs = 0, maxSidePx = 96))
        assertNull("no frame there", stills.still(video, ClipTransform(), sourceUs = 3_000_000, maxSidePx = 96))
    }
}
