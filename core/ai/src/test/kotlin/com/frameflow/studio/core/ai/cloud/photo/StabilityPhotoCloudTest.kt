package com.frameflow.studio.core.ai.cloud.photo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.cloud.CloudBed
import com.frameflow.studio.core.ai.cloud.CloudOutcome
import com.frameflow.studio.core.ai.cloud.CloudOutput
import com.frameflow.studio.core.ai.cloud.CloudWork
import com.frameflow.studio.core.ai.cloud.StabilityClient
import com.frameflow.studio.core.ai.testLocator
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.media.photo.UprightPictures
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.OwnedMedia
import com.frameflow.studio.core.model.ai.CloudError
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.RecordedRequest
import okio.Buffer
import okio.ByteString.Companion.encodeUtf8
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StabilityPhotoCloudTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val pictures = UprightPictures(context)
    private lateinit var bed: CloudBed
    private lateinit var locator: MediaLocator
    private lateinit var cloud: StabilityPhotoCloud
    private lateinit var work: TestWork
    private lateinit var turnedFile: File
    private lateinit var turned: MediaAsset

    /** A dot of radius 20 px at (150, 100) of the upright 300 × 400 photo. */
    private val strokes = listOf(BrushStroke(listOf(BrushPoint(0.5f, 0.25f)), 0.05f, false))

    @Before
    fun setUp() {
        bed = CloudBed(folder.newFolder("stores"))
        locator = testLocator(folder.newFolder("media"))
        cloud = StabilityPhotoCloud(StabilityClient(bed.http), pictures, locator, Dispatchers.IO)
        work = TestWork(folder.newFolder("results"))
        turnedFile = File(folder.root, "turned.png")
        turned = picture(turnedFile, rotationDegrees = 90)
    }

    @After
    fun tearDown() = bed.close()

    /** A 400 × 300 picture, red on its left half and blue on its right, stored turned by [rotationDegrees]. */
    private fun picture(file: File, rotationDegrees: Int = 0, uri: String = Uri.fromFile(file).toString()): MediaAsset {
        val bitmap = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.RED)
        Canvas(bitmap).drawRect(200f, 0f, 400f, 300f, Paint().apply { color = Color.BLUE })
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return MediaAsset(id = file.nameWithoutExtension, uri = uri, kind = MediaKind.IMAGE, displayName = file.name, mimeType = "image/png", width = 400, height = 300, rotationDegrees = rotationDegrees)
    }

    private fun upright(asset: MediaAsset, projectId: String = PROJECT): Bitmap =
        checkNotNull(pictures.decode(locator.uriOf(asset, projectId), asset.rotationDegrees, Int.MAX_VALUE))

    private fun decode(file: File): Bitmap = checkNotNull(BitmapFactory.decodeFile(file.path))

    /** Answers every erase with a PNG of [colour], [scale] times the size of the tile it was sent. */
    private fun answer(colour: Int, scale: Float = 1f) {
        bed.server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val sent = parts(request).getValue("image").second
                val tile = checkNotNull(BitmapFactory.decodeByteArray(sent, 0, sent.size))
                val reply = Bitmap.createBitmap((tile.width * scale).toInt(), (tile.height * scale).toInt(), Bitmap.Config.ARGB_8888)
                reply.eraseColor(colour)
                val png = ByteArrayOutputStream().also { reply.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
                return MockResponse.Builder().code(200).addHeader("Content-Type", "image/png").body(Buffer().write(png)).build()
            }
        }
    }

    /** Each part of [request]'s multipart body by name: its headers and its bytes. */
    private fun parts(request: RecordedRequest): Map<String, Pair<String, ByteArray>> {
        val boundary = checkNotNull(request.headers["Content-Type"]).substringAfter("boundary=")
        val body = checkNotNull(request.body)
        val delimiter = "--$boundary".encodeUtf8()
        val gap = "\r\n\r\n".encodeUtf8()
        val parts = mutableMapOf<String, Pair<String, ByteArray>>()
        var at = body.indexOf(delimiter)
        while (at >= 0) {
            val start = at + delimiter.size + 2
            val next = body.indexOf(delimiter, start)
            if (next < 0) break
            val part = body.substring(start, next - 2)
            val split = part.indexOf(gap)
            val headers = part.substring(0, split).utf8()
            val name = checkNotNull(Regex("name=\"([^\"]+)\"").find(headers)).groupValues[1]
            parts[name] = headers to part.substring(split + gap.size).toByteArray()
            at = next
        }
        return parts
    }

    private suspend fun erased(photo: MediaAsset = turned, brush: List<BrushStroke> = strokes): Bitmap {
        val result = assertIs<CloudOutcome.Ok<CloudOutput>>(cloud.erase(PROJECT, photo, brush, work)).value
        val file = assertIs<CloudOutput.FileResult>(result)
        assertEquals("image/png", file.mimeType)
        return decode(file.file)
    }

    @Test
    fun aTurnedPhotoIsErasedWhereBrushed() = runBlocking<Unit> {
        answer(Color.GREEN)

        val result = erased()

        val upright = upright(turned)
        assertEquals(300 to 400, result.width to result.height)
        assertEquals(Color.GREEN, result.getPixel(150, 100))
        assertEquals(upright.getPixel(10, 390), result.getPixel(10, 390))
        assertEquals(upright.getPixel(150, 150), result.getPixel(150, 150)) // in the tile, outside the brush
        assertEquals(Color.RED, result.getPixel(150, 150))
    }

    @Test
    fun theTileIsAJpegAndTheMaskAnEightBitPngOfTheSameSize() = runBlocking<Unit> {
        answer(Color.GREEN)

        erased()

        val parts = parts(bed.server.takeRequest())
        assertTrue(parts.getValue("image").first.contains("Content-Type: image/jpeg"))
        assertTrue(parts.getValue("mask").first.contains("Content-Type: image/png"))
        val sent = parts.getValue("image").second
        val tile = checkNotNull(BitmapFactory.decodeByteArray(sent, 0, sent.size))
        val maskPng = parts.getValue("mask").second
        assertEquals(8 to 0, maskPng[24].toInt() to maskPng[25].toInt()) // IHDR: 8 bits, grey
        val mask = checkNotNull(BitmapFactory.decodeByteArray(maskPng, 0, maskPng.size))
        assertEquals(169 to 169, tile.width to tile.height)
        assertEquals(tile.width to tile.height, mask.width to mask.height)
        val values = (0 until mask.width).flatMap { x -> (0 until mask.height).map { y -> Color.red(mask.getPixel(x, y)) } }.toSet()
        assertEquals(setOf(0, 255), values)
        assertEquals(255, Color.red(mask.getPixel(84, 84)))
        assertEquals(0, Color.red(mask.getPixel(0, 0)))
    }

    @Test
    fun anAnswerOfAnotherSizeIsScaledToTheTile() = runBlocking<Unit> {
        answer(Color.GREEN, scale = 0.5f)

        val result = erased()

        assertEquals(300 to 400, result.width to result.height)
        assertEquals(Color.GREEN, result.getPixel(150, 100))
        assertEquals(Color.RED, result.getPixel(150, 150))
    }

    @Test
    fun theOriginalFileIsUntouched() = runBlocking<Unit> {
        val before = turnedFile.readBytes()
        answer(Color.GREEN)

        erased()

        assertTrue(before.contentEquals(turnedFile.readBytes()))
    }

    @Test
    fun aPhotoOfTheProjectIsReadFromItsFolder() = runBlocking<Unit> {
        val owned = picture(File(locator.projectMediaDir(PROJECT), "erase-a.png"), uri = OwnedMedia.projectUri("erase-a.png"))
        answer(Color.GREEN)

        val result = erased(owned)

        assertEquals(400 to 300, result.width to result.height)
        assertEquals(Color.GREEN, result.getPixel(200, 75))
        assertEquals(Color.BLUE, result.getPixel(390, 290))
    }

    @Test
    fun anUnreadablePhotoSendsNothing() = runBlocking<Unit> {
        val missing = turned.copy(uri = Uri.fromFile(File(folder.root, "gone.png")).toString())

        assertEquals(CloudOutcome.Failed(CloudError.Unreadable), cloud.erase(PROJECT, missing, strokes, work))
        assertEquals(0, bed.server.requestCount)
    }

    @Test
    fun aBrushTakenOffAgainSendsNothing() = runBlocking<Unit> {
        val takenOff = strokes + strokes.map { it.copy(erase = true) }

        assertEquals(CloudOutcome.Failed(CloudError.Unreadable), cloud.erase(PROJECT, turned, takenOff, work))
        assertEquals(0, bed.server.requestCount)
    }

    @Test
    fun aRefusalKeepsNothing() = runBlocking<Unit> {
        bed.server.enqueue(bed.json("""{"name":"payment_required","errors":["Your account has no credits."]}""", code = 402))

        assertEquals(CloudOutcome.Failed(CloudError.NoCredits), cloud.erase(PROJECT, turned, strokes, work))
        assertTrue(work.dir.listFiles().orEmpty().none { it.length() > 0 })
    }

    @Test
    fun aResultThatCannotBeKeptSaysThePhoneIsFull() = runBlocking<Unit> {
        answer(Color.GREEN)
        work.unwritableFrom = 2 // the answer is written; the result cannot be

        assertEquals(CloudOutcome.Failed(CloudError.NoSpace), cloud.erase(PROJECT, turned, strokes, work))
    }

    /** A 100 × 80 photo, small enough to upscale or enhance. */
    private fun small(): MediaAsset {
        val file = File(folder.root, "small.png")
        val bitmap = Bitmap.createBitmap(100, 80, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.RED)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return MediaAsset(id = "small", uri = Uri.fromFile(file).toString(), kind = MediaKind.IMAGE, displayName = file.name, mimeType = "image/png", width = 100, height = 80)
    }

    /** The server's next answer: a PNG of [width] × [height]. */
    private fun answerOfSize(width: Int, height: Int) {
        val reply = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        reply.eraseColor(Color.GREEN)
        val png = ByteArrayOutputStream().also { reply.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        bed.server.enqueue(MockResponse.Builder().code(200).addHeader("Content-Type", "image/png").body(Buffer().write(png)).build())
    }

    private fun resultOf(outcome: CloudOutcome<CloudOutput>): File {
        val result = assertIs<CloudOutput.FileResult>(assertIs<CloudOutcome.Ok<CloudOutput>>(outcome).value)
        assertEquals("image/png", result.mimeType)
        return result.file
    }

    @Test
    fun twoTimesIsTheFourTimesAnswerHalved() = runBlocking<Unit> {
        answerOfSize(400, 320)

        val result = decode(resultOf(cloud.upscale(PROJECT, small(), 2, work)))

        assertEquals(200 to 160, result.width to result.height)
        assertEquals(1, work.dir.listFiles().orEmpty().count { it.isFile }, "the four-times answer is let go")
    }

    @Test
    fun fourTimesIsTheAnswer() = runBlocking<Unit> {
        answerOfSize(400, 320)

        val result = decode(resultOf(cloud.upscale(PROJECT, small(), 4, work)))

        assertEquals(400 to 320, result.width to result.height)
        assertEquals(1, work.dir.listFiles().orEmpty().count { it.isFile })
    }

    @Test
    fun theUprightPhotoIsSentAsAPng() = runBlocking<Unit> {
        answerOfSize(1200, 1600)

        resultOf(cloud.upscale(PROJECT, turned, 4, work))

        val request = bed.server.takeRequest()
        assertEquals("/v2beta/stable-image/upscale/fast", request.url.encodedPath)
        val image = parts(request).getValue("image")
        assertTrue(image.first.contains("Content-Type: image/png"))
        val sent = checkNotNull(BitmapFactory.decodeByteArray(image.second, 0, image.second.size))
        assertEquals(300 to 400, sent.width to sent.height)
    }

    @Test
    fun aBlankDescriptionSendsTheDefault() = runBlocking<Unit> {
        answerOfSize(400, 320)

        resultOf(cloud.enhance(PROJECT, small(), "  ", work))

        val request = bed.server.takeRequest()
        assertEquals("/v2beta/stable-image/upscale/conservative", request.url.encodedPath)
        assertEquals("A high-quality photo", parts(request).getValue("prompt").second.decodeToString())
    }

    @Test
    fun aDescriptionIsSentTrimmed() = runBlocking<Unit> {
        answerOfSize(400, 320)

        resultOf(cloud.enhance(PROJECT, small(), "  a red wall ", work))

        assertEquals("a red wall", parts(bed.server.takeRequest()).getValue("prompt").second.decodeToString())
    }

    @Test
    fun aPhotoTheRulesRefuseIsNotSent() = runBlocking<Unit> {
        // 1600 px is too long a side to upscale, and 3.2 to 1 too long a shape to enhance.
        val file = File(folder.root, "wide.png")
        val bitmap = Bitmap.createBitmap(1600, 500, Bitmap.Config.ARGB_8888)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val wide = small().copy(id = "wide", uri = Uri.fromFile(file).toString(), displayName = file.name, width = 1600, height = 500)

        assertEquals(CloudOutcome.Failed(CloudError.TooLarge), cloud.upscale(PROJECT, wide, 2, work))
        assertEquals(CloudOutcome.Failed(CloudError.TooLarge), cloud.enhance(PROJECT, wide, null, work))
        assertEquals(0, bed.server.requestCount)
    }

    @Test
    fun anUnreadablePhotoIsNotUpscaled() = runBlocking<Unit> {
        val missing = turned.copy(uri = Uri.fromFile(File(folder.root, "gone.png")).toString())

        assertEquals(CloudOutcome.Failed(CloudError.Unreadable), cloud.upscale(PROJECT, missing, 2, work))
        assertEquals(CloudOutcome.Failed(CloudError.Unreadable), cloud.enhance(PROJECT, missing, "x", work))
        assertEquals(0, bed.server.requestCount)
    }

    private class TestWork(val dir: File) : CloudWork {
        private var next = 0
        override val jobId = "job1"

        /** Files from this one on go to a folder that is not there, as when the phone is full. */
        var unwritableFrom = Int.MAX_VALUE

        override fun progress(fraction: Float?) = Unit

        override fun newFile(extension: String): File {
            val n = ++next
            return File(if (n >= unwritableFrom) File(dir, "gone") else dir, "job1-$n.$extension")
        }

        override suspend fun remember(operation: String, model: String) = Unit
    }

    private companion object {
        const val PROJECT = "p1"
    }
}
