package com.frameflow.studio.core.media.device

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.media.analysis.FrameSampler
import com.frameflow.studio.core.media.autoedit.PictureWriter
import com.frameflow.studio.core.media.device.DeviceMedia.colourAt
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The pictures AI Auto Edit sends, drawn on the phone from decoded frames and photos. */
@RunWith(AndroidJUnit4::class)
class AutoEditInputsDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dir = File(context.cacheDir, "auto-edit-inputs-device-test")
    private val writer = PictureWriter(context, FrameSampler(context), Dispatchers.IO)

    @After
    fun clear() {
        dir.deleteRecursively()
    }

    @Test
    fun picturesAreDecodedAndFitInTheirSquare() {
        val times = listOf(300_000L, 1_000_000L, 1_700_000L)
        val video = TestMedia.textureVideo(context)

        val started = SystemClock.elapsedRealtime()
        val files = write(video, times)
        // An emulator figure for the decisions file: counts, bytes and milliseconds only.
        Log.w(
            "FfDiag",
            "auto edit pictures: ${files.size} at $SIDE px from the ${TestMedia.TEXTURE_WIDTH}×${TestMedia.TEXTURE_HEIGHT} texture video, " +
                "${files.values.sumOf { it.length() }} B in all, largest ${files.values.maxOfOrNull { it.length() } ?: 0} B, " +
                "in ${SystemClock.elapsedRealtime() - started} ms",
        )

        assertEquals(times.toSet(), files.keys)
        val height = SIDE * TestMedia.TEXTURE_HEIGHT / TestMedia.TEXTURE_WIDTH
        for (file in files.values) {
            val picture = decode(file)
            assertEquals("${picture.width}×${picture.height}", SIDE, max(picture.width, picture.height))
            assertTrue("${picture.width}×${picture.height}", abs(picture.height - height) <= 1)
            assertNoMetadata(file)
        }
    }

    @Test
    fun portraitVideoPictureIsUpright() {
        val texture = TestMedia.textureVideo(context)
        val sideways = TestMedia.sideways(context, texture)
        check(sideways.rotationDegrees == 90) { "The sideways video came out as $sideways" }

        val upright = decode(write(texture, listOf(1_000_000L)).values.single())
        val turned = decode(write(sideways, listOf(1_000_000L)).values.single())

        assertEquals(upright.height to upright.width, turned.width to turned.height)
        // Turned a quarter clockwise, the red left half is on top.
        val twoColours = decode(write(TestMedia.sideways(context, TestMedia.twoColourVideo(context)), listOf(500_000L)).values.single())
        // Upright and in the square: API 27 and later fill the square with a small frame, API 26 keeps its size.
        val shape = "${twoColours.width}×${twoColours.height}"
        assertTrue(shape, twoColours.height in TestMedia.WIDTH..SIDE)
        assertTrue(shape, abs(twoColours.width * TestMedia.WIDTH - twoColours.height * TestMedia.HEIGHT) <= TestMedia.WIDTH)
        assertEquals("red", twoColours.colourAt(0.5f, 0.25f))
        assertEquals("blue", twoColours.colourAt(0.5f, 0.75f))
    }

    @Test
    fun aPhotoIsTurnedUprightAndLeavesItsMetadataBehind() {
        val photo = taggedPhoto()

        val picture = write(photo, listOf(null)).getValue(null)

        val bitmap = decode(picture)
        assertEquals(SIDE, bitmap.height)
        assertTrue("${bitmap.width}×${bitmap.height}", abs(bitmap.width - SIDE * 3 / 4) <= 1)
        assertEquals("red", bitmap.colourAt(0.5f, 0.25f))
        assertEquals("blue", bitmap.colourAt(0.5f, 0.75f))
        assertNoMetadata(picture)
    }

    @Test
    fun whatCannotBeReadIsLeftOut() {
        val video = MediaAsset("gone", Uri.fromFile(File(dir, "gone.mp4")).toString(), MediaKind.VIDEO, "gone.mp4", durationUs = 2_000_000)
        val photo = MediaAsset("gone-photo", Uri.fromFile(File(dir, "gone.jpg")).toString(), MediaKind.IMAGE, "gone.jpg", width = 640, height = 480)
        val seen = mutableListOf<Long?>()
        dir.mkdirs()

        val fromVideo = runBlocking { writer.write(video, listOf(500_000L, 1_000_000L), SIDE, QUALITY, onEach = { seen += it }) { File(dir, "v-$it.jpg") } }
        val fromPhoto = runBlocking { writer.write(photo, listOf(null), SIDE, QUALITY, onEach = { seen += it }) { File(dir, "p-$it.jpg") } }

        assertEquals(emptySet<Long?>(), fromVideo)
        assertEquals(emptySet<Long?>(), fromPhoto)
        assertEquals(listOf(500_000L, 1_000_000L, null), seen)
        assertEquals(0, dir.list()!!.size)
    }

    private fun write(asset: MediaAsset, times: List<Long?>): Map<Long?, File> {
        dir.mkdirs()
        val files = times.associateWith { File(dir, "${asset.id}-${it ?: "photo"}.jpg") }
        val written = runBlocking { writer.write(asset, times, SIDE, QUALITY) { files.getValue(it) } }
        return files.filterKeys { it in written }
    }

    private fun decode(file: File): Bitmap = checkNotNull(BitmapFactory.decodeFile(file.path)) { "$file is not a picture" }

    /** A 640×480 JPEG, red on the left and blue on the right, that says where, when and on what it was taken, turned a quarter. */
    private fun taggedPhoto(): MediaAsset {
        val file = File(dir.apply { mkdirs() }, "tagged.jpg")
        val bitmap = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply {
            drawRect(0f, 0f, 320f, 480f, Paint().apply { color = Color.RED })
            drawRect(320f, 0f, 640f, 480f, Paint().apply { color = Color.BLUE })
        }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        bitmap.recycle()
        ExifInterface(file.path).apply {
            setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2026:12:30 10:15:00")
            setLatLong(3.139, 101.687)
            setAttribute(ExifInterface.TAG_MAKE, "Device test")
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }
        check(app1Segments(file) > 0) { "The test photo has no metadata to lose" }
        return MediaAsset("tagged", Uri.fromFile(file).toString(), MediaKind.IMAGE, "tagged.jpg", width = 640, height = 480, rotationDegrees = 90)
    }

    private fun assertNoMetadata(file: File) {
        val exif = ExifInterface(file.path)
        for (tag in IDENTIFYING_TAGS) assertNull("$file has $tag", exif.getAttribute(tag))
        // ExifInterface reads an orientation it does not find as 0 (undefined), never as null.
        assertEquals("$file is turned by its EXIF", ExifInterface.ORIENTATION_UNDEFINED, exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, -1))
        assertFalse("$file has a place", exif.latLong != null)
        assertEquals("EXIF or XMP segments in $file", 0, app1Segments(file))
    }

    /** How many APP1 segments (where EXIF and XMP live) come before the picture's data. */
    private fun app1Segments(file: File): Int {
        val bytes = file.readBytes()
        check(bytes.size > 4 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()) { "$file is not a JPEG" }
        var found = 0
        var at = 2
        while (at + 4 <= bytes.size && bytes[at] == 0xFF.toByte()) {
            val marker = bytes[at + 1].toInt() and 0xFF
            if (marker == START_OF_SCAN) break
            if (marker == APP1) found++
            at += 2 + ((bytes[at + 2].toInt() and 0xFF) shl 8 or (bytes[at + 3].toInt() and 0xFF))
        }
        return found
    }

    private companion object {
        const val SIDE = 384
        const val QUALITY = 70
        const val APP1 = 0xE1
        const val START_OF_SCAN = 0xDA
        val IDENTIFYING_TAGS = listOf(
            ExifInterface.TAG_DATETIME,
            ExifInterface.TAG_DATETIME_ORIGINAL,
            ExifInterface.TAG_GPS_LATITUDE,
            ExifInterface.TAG_GPS_LONGITUDE,
            ExifInterface.TAG_MAKE,
            ExifInterface.TAG_MODEL,
            ExifInterface.TAG_SOFTWARE,
        )
    }
}
