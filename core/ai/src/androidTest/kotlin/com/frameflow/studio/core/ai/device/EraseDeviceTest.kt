package com.frameflow.studio.core.ai.device

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.cloud.CloudAccounts
import com.frameflow.studio.core.ai.cloud.CloudHosts
import com.frameflow.studio.core.ai.cloud.CloudHttp
import com.frameflow.studio.core.ai.cloud.CloudOutcome
import com.frameflow.studio.core.ai.cloud.CloudOutput
import com.frameflow.studio.core.ai.cloud.CloudWork
import com.frameflow.studio.core.ai.cloud.KeyVault
import com.frameflow.studio.core.ai.cloud.KeystoreKeyCipher
import com.frameflow.studio.core.ai.cloud.StabilityClient
import com.frameflow.studio.core.ai.cloud.photo.BrushMask
import com.frameflow.studio.core.ai.cloud.photo.BrushPoint
import com.frameflow.studio.core.ai.cloud.photo.BrushStroke
import com.frameflow.studio.core.ai.cloud.photo.StabilityPhotoCloud
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.media.files.MediaDirectories
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.media.photo.UprightPictures
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ai.AiProviderId
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.ZoneOffset
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import okio.ByteString.Companion.encodeUtf8
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Erase and the fast upscaler on the phone itself: Stability's key sealed by the real Android
 * Keystore, consent kept in DataStore, OkHttp and the phone's own picture codecs, with a
 * MockWebServer on this phone standing in for Stability AI. Every pixel the brush did not touch
 * comes back exactly as it was, and 2× is the four-times answer read at half its size.
 */
@RunWith(AndroidJUnit4::class)
class EraseDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val root = File(context.cacheDir, "erase-device-test")
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val server = MockWebServer()
    private val work = DeviceWork(File(root, "results"))
    private lateinit var cloud: StabilityPhotoCloud

    @Before
    fun setUp(): Unit = runBlocking {
        root.deleteRecursively()
        File(root, "results").mkdirs()
        server.dispatcher = Answers()
        server.start()
        val keys = KeyVault(PreferenceDataStoreFactory.create(scope = scope) { File(root, "ai_keys.preferences_pb") }, KeystoreKeyCipher(), Dispatchers.IO)
        val accounts = CloudAccounts(PreferenceDataStoreFactory.create(scope = scope) { File(root, "ai_cloud.preferences_pb") }, keys, Clock.System) { ZoneOffset.UTC }
        keys.save(AiProviderId.STABILITY, "sk-abcdefgh")
        accounts.allow(AiProviderId.STABILITY)
        val hosts = CloudHosts(AiProviderId.entries.associateWith { server.url("/") }, listOf(server.hostName), requireHttps = false)
        val http = CloudHttp(CloudHttp.newClient("device-test"), accounts, keys, accounts, { true }, hosts, Clock.System)
        val locator = MediaLocator(
            MediaDirectories(File(root, "projects"), File(root, "sounds"), File(root, "fonts"), File(root, "waveforms"), File(root, "analysis"), File(root, "music"), File(root, "art"), File(root, "templates"), File(root, "placeholders")),
        )
        cloud = StabilityPhotoCloud(StabilityClient(http), UprightPictures(context), locator, Dispatchers.IO)
    }

    @After
    fun tearDown() {
        server.close()
        scope.cancel()
        root.deleteRecursively()
    }

    @Test
    fun everyUnbrushedPixelIsUnchanged() = runBlocking<Unit> {
        val source = noise("noise.png", WIDTH, HEIGHT, seed = 6)
        val strokes = listOf(BrushStroke(listOf(BrushPoint(0.4f, 0.5f), BrushPoint(0.6f, 0.5f)), 0.03f, false))

        val started = SystemClock.elapsedRealtime()
        val out = resultOf(cloud.erase(PROJECT, photo(source, WIDTH, HEIGHT), strokes, work))
        Log.w("FfDiag", "erase $WIDTH × $HEIGHT in ${SystemClock.elapsedRealtime() - started} ms")

        val result = decode(out)
        val original = decode(source)
        try {
            assertEquals(WIDTH to HEIGHT, result.width to result.height)
            val mask = BrushMask.render(strokes, WIDTH, HEIGHT)
            val kept = IntArray(WIDTH)
            val got = IntArray(WIDTH)
            var brushed = 0
            var changedOutside = 0
            for (y in 0 until HEIGHT) {
                original.getPixels(kept, 0, WIDTH, 0, y, WIDTH, 1)
                result.getPixels(got, 0, WIDTH, 0, y, WIDTH, 1)
                for (x in 0 until WIDTH) {
                    if (mask[y * WIDTH + x] != 0.toByte()) brushed++ else if (got[x] != kept[x]) changedOutside++
                }
            }
            assertTrue("the brush covers part of the photo", brushed > 0)
            assertEquals("pixels changed outside the brush", 0, changedOutside)
            assertEquals(Color.GREEN, result.getPixel(2000, 1500))
        } finally {
            result.recycle()
            original.recycle()
        }
    }

    @Test
    fun twoTimesUpscaleIsHalfTheAnswer() = runBlocking<Unit> {
        val small = noise("small.png", 500, 400, seed = 7)

        val out = resultOf(cloud.upscale(PROJECT, photo(small, 500, 400), 2, work))

        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(out.path, it) }
        assertEquals(1000 to 800, size.outWidth to size.outHeight)
        assertEquals("/v2beta/stable-image/upscale/fast", server.takeRequest().url.encodedPath)
    }

    /** A [width] × [height] opaque PNG of noise from [seed], in the test's folder. */
    private fun noise(name: String, width: Int, height: Int, seed: Long): File {
        val random = Random(seed)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            val row = IntArray(width)
            for (y in 0 until height) {
                for (x in 0 until width) row[x] = Color.BLACK or (random.nextInt() and 0xFFFFFF)
                bitmap.setPixels(row, 0, width, 0, y, width, 1)
            }
            bitmap.setHasAlpha(false)
            val file = File(root, name)
            file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            return file
        } finally {
            bitmap.recycle()
        }
    }

    private fun photo(file: File, width: Int, height: Int) = MediaAsset(
        id = file.nameWithoutExtension,
        uri = Uri.fromFile(file).toString(),
        kind = MediaKind.IMAGE,
        displayName = file.name,
        mimeType = "image/png",
        width = width,
        height = height,
    )

    private fun resultOf(outcome: CloudOutcome<CloudOutput>): File {
        val ok = outcome as? CloudOutcome.Ok ?: throw AssertionError("Not done: $outcome")
        val result = ok.value as CloudOutput.FileResult
        assertEquals("image/png", result.mimeType)
        return result.file
    }

    private fun decode(file: File): Bitmap =
        checkNotNull(BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 })) { "${file.name} is not a picture" }

    /** Erase is answered with a 512 × 512 green PNG; the fast upscaler with a PNG four times the size of the picture sent. */
    private class Answers : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
            val png = when (request.url.encodedPath) {
                "/v2beta/stable-image/edit/erase" -> png(512, 512, Color.GREEN)
                "/v2beta/stable-image/upscale/fast" -> sentSize(request).let { (width, height) -> png(width * 4, height * 4, Color.BLUE) }
                else -> return MockResponse.Builder().code(404).build()
            }
            return MockResponse.Builder().code(200).addHeader("Content-Type", "image/png").body(Buffer().write(png)).build()
        }

        private fun png(width: Int, height: Int, colour: Int): ByteArray {
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(colour) }
            try {
                return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
            } finally {
                bitmap.recycle()
            }
        }

        /** The width and height of the picture in [request]'s "image" part. */
        private fun sentSize(request: RecordedRequest): Pair<Int, Int> {
            val body = checkNotNull(request.body)
            val boundary = checkNotNull(request.headers["Content-Type"]).substringAfter("boundary=")
            val start = body.indexOf("\r\n\r\n".encodeUtf8(), body.indexOf("name=\"image\"".encodeUtf8())) + 4
            val end = body.indexOf("\r\n--$boundary".encodeUtf8(), start)
            val bytes = body.substring(start, end).toByteArray()
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            return options.outWidth to options.outHeight
        }
    }

    private class DeviceWork(private val dir: File) : CloudWork {
        private var next = 0
        override val jobId = "job1"

        override fun progress(fraction: Float?) = Unit

        override fun newFile(extension: String): File = File(dir, "job1-${++next}.$extension")

        override suspend fun remember(operation: String, model: String) = Unit
    }

    private companion object {
        const val PROJECT = "p1"
        const val WIDTH = 4000
        const val HEIGHT = 3000
    }
}
