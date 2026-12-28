package com.frameflow.studio.core.ai.cloud.generate

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.cloud.CloudBed
import com.frameflow.studio.core.ai.cloud.CloudJobKind
import com.frameflow.studio.core.ai.cloud.CloudJobRecord
import com.frameflow.studio.core.ai.cloud.CloudOutcome
import com.frameflow.studio.core.ai.cloud.CloudOutput
import com.frameflow.studio.core.ai.cloud.CloudWork
import com.frameflow.studio.core.ai.cloud.GeminiVideoClient
import com.frameflow.studio.core.ai.cloud.VeoModel
import com.frameflow.studio.core.ai.cloud.VeoModelStore
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.media.photo.UprightPictures
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.VideoAspect
import java.io.File
import java.util.Base64
import kotlin.math.max
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GeminiVideoMakerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private lateinit var bed: CloudBed
    private lateinit var store: VeoModelStore
    private lateinit var maker: GeminiVideoMaker
    private lateinit var work: TestWork

    /** Each read of the time moves it on by a tenth of a second, so waiting can run out without waiting. */
    private var now = START
    private val clock = Clock { now.also { now += TICK } }
    private var storeNow = START

    @Before
    fun setUp() {
        bed = CloudBed(folder.newFolder("stores"))
        store = VeoModelStore(PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "veo.preferences_pb") }, Clock { storeNow })
        maker = GeminiVideoMaker(GeminiVideoClient(bed.http), store, UprightPictures(context), clock, Dispatchers.IO, pollMillis = 10, maxWaitMillis = 2_000)
        work = TestWork(folder.newFolder("results"))
    }

    @After
    fun tearDown() {
        bed.close()
        scope.cancel()
    }

    private val videoUri get() = bed.server.url("/v1beta/files/f1:download?alt=media").toString()

    private fun started(name: String = "models/veo-x/operations/op1") = bed.json("""{"name":"$name"}""")

    private fun running() = bed.json("""{"done":false}""")

    private fun doneWith(uri: String) =
        bed.json("""{"done":true,"response":{"generateVideoResponse":{"generatedSamples":[{"video":{"uri":"$uri"}}]}}}""")

    private fun mp4(body: String) = MockResponse.Builder().code(200).addHeader("Content-Type", "video/mp4").body(body).build()

    /** A [width] × [height] photo as a PNG file, by its uri. */
    private fun photo(width: Int, height: Int): String {
        val file = File(folder.root, "photo-$width-$height.png")
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF3366CC.toInt()) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return Uri.fromFile(file).toString()
    }

    private fun sizeOf(bytes: ByteArray): Pair<Int, Int> {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        return bounds.outWidth to bounds.outHeight
    }

    @Test
    fun aPhotoIsSentAsAJpegNoLongerThan2048() = runBlocking<Unit> {
        bed.server.enqueue(started())
        bed.server.enqueue(doneWith(videoUri))
        bed.server.enqueue(mp4("VIDEO"))

        maker.make("models/veo-x", "waves", photo(4000, 3000), VideoAspect.WIDE, 8, work)

        val body = Json.parseToJsonElement(bed.server.takeRequest().body!!.utf8()).jsonObject
        val instance = body["instances"]!!.jsonArray[0].jsonObject
        assertEquals("waves", instance["prompt"]!!.jsonPrimitive.content)
        val image = instance["image"]!!.jsonObject
        assertEquals("image/jpeg", image["mimeType"]!!.jsonPrimitive.content)
        val (width, height) = sizeOf(Base64.getDecoder().decode(image["bytesBase64Encoded"]!!.jsonPrimitive.content))
        assertEquals(2048, max(width, height))
        assertEquals(1536, minOf(width, height))
    }

    @Test
    fun aPhotoThatCannotBeReadSendsNothing() = runBlocking<Unit> {
        val missing = Uri.fromFile(File(folder.root, "missing.png")).toString()

        assertEquals(CloudOutcome.Failed(CloudError.Unreadable), maker.make("models/veo-x", "waves", missing, VideoAspect.WIDE, 8, work))
        assertEquals(0, bed.server.requestCount)
    }

    @Test
    fun theOperationIsRememberedThenCheckedUntilDone() = runBlocking<Unit> {
        bed.server.enqueue(started())
        bed.server.enqueue(running())
        bed.server.enqueue(doneWith(videoUri))
        bed.server.enqueue(mp4("VIDEO"))

        val out = (maker.make("models/veo-x", "waves", null, VideoAspect.TALL, 4, work) as CloudOutcome.Ok).value as CloudOutput.FileResult

        assertEquals("models/veo-x/operations/op1" to "models/veo-x", work.remembered)
        assertEquals("video/mp4", out.mimeType)
        assertEquals("mp4", out.file.extension)
        assertEquals("VIDEO", out.file.readText())
        assertEquals(work.dir, out.file.parentFile, "the job's own file, so it goes with the job")
        val start = Json.parseToJsonElement(bed.server.takeRequest().body!!.utf8()).jsonObject
        assertNull(start["instances"]!!.jsonArray[0].jsonObject["image"], "no photo, so none is sent")
        assertEquals("/v1beta/models/veo-x/operations/op1", bed.server.takeRequest().url.encodedPath)
        assertEquals(1, bed.used(AiProviderId.GEMINI), "only the request itself is counted")
    }

    @Test
    fun aFilteredVideoSaysSo() = runBlocking<Unit> {
        bed.server.enqueue(started())
        bed.server.enqueue(bed.json("""{"done":true,"response":{"generateVideoResponse":{"raiMediaFilteredCount":1}}}"""))

        assertEquals(CloudOutcome.Failed(CloudError.ContentFiltered), maker.make("models/veo-x", "waves", null, VideoAspect.WIDE, 8, work))
        assertEquals(emptyList(), work.dir.list()!!.toList())
    }

    @Test
    fun aFailedVideoSaysWhatGoogleSaid() = runBlocking<Unit> {
        bed.server.enqueue(started())
        bed.server.enqueue(bed.json("""{"done":true,"error":{"code":400,"message":"Duration not supported"}}"""))

        assertEquals(
            CloudOutcome.Failed(CloudError.ProviderMessage("Duration not supported")),
            maker.make("models/veo-x", "waves", null, VideoAspect.WIDE, 8, work),
        )
    }

    @Test
    fun noAnswerInTimeTimesOut() = runBlocking<Unit> {
        bed.server.enqueue(started())
        repeat(60) { bed.server.enqueue(running()) }

        assertEquals(CloudOutcome.Failed(CloudError.TimedOut), maker.make("models/veo-x", "waves", null, VideoAspect.WIDE, 8, work))
        assertEquals(emptyList(), work.dir.list()!!.toList())
    }

    @Test
    fun resumeChecksTheSavedOperation() = runBlocking<Unit> {
        bed.server.enqueue(doneWith(videoUri))
        bed.server.enqueue(mp4("VIDEO"))
        val record = CloudJobRecord(
            "j1", "video", CloudJobKind.VIDEO, AiProviderId.GEMINI,
            startedAtMillis = START, operation = "models/veo-x/operations/7", model = "models/veo-x",
        )

        val out = (maker.resume(work, record) as CloudOutcome.Ok).value as CloudOutput.FileResult

        assertEquals("/v1beta/models/veo-x/operations/7", bed.server.takeRequest().url.encodedPath)
        assertEquals("VIDEO", out.file.readText())
        assertEquals(0, bed.used(AiProviderId.GEMINI), "a check is not a new request")
    }

    @Test
    fun aResumedJobPastItsTimeIsCheckedOnceThenGivenUp() = runBlocking<Unit> {
        bed.server.enqueue(running())
        val record = CloudJobRecord(
            "j1", "video", CloudJobKind.VIDEO, AiProviderId.GEMINI,
            startedAtMillis = START - 2_000, operation = "models/veo-x/operations/7", model = "models/veo-x",
        )

        assertEquals(CloudOutcome.Failed(CloudError.TimedOut), maker.resume(work, record))
        assertEquals(1, bed.server.requestCount, "a video that finished while the app was closed is still fetched")
    }

    @Test
    fun aMomentWithoutAnAnswerKeepsWaiting() = runBlocking<Unit> {
        bed.server.enqueue(started())
        bed.server.enqueue(bed.json("""{"error":{"message":"busy"}}""", code = 503))
        bed.server.enqueue(doneWith(videoUri))
        bed.server.enqueue(bed.json("""{"error":{"message":"busy"}}""", code = 503))
        bed.server.enqueue(mp4("VIDEO"))

        val out = (maker.make("models/veo-x", "waves", null, VideoAspect.WIDE, 8, work) as CloudOutcome.Ok).value as CloudOutput.FileResult

        assertEquals("VIDEO", out.file.readText())
        assertEquals(5, bed.server.requestCount)
    }

    @Test
    fun aRefusedCheckEndsTheWait() = runBlocking<Unit> {
        bed.server.enqueue(started())
        bed.server.enqueue(bed.json("""{"error":{"message":"API key not valid"}}""", code = 401))

        assertEquals(CloudOutcome.Failed(CloudError.KeyRejected), maker.make("models/veo-x", "waves", null, VideoAspect.WIDE, 8, work))
        assertEquals(2, bed.server.requestCount)
    }

    @Test
    fun theModelsListIsReadOnceADay() = runBlocking<Unit> {
        val list = """{"models":[{"name":"models/veo-3.1-generate-preview","displayName":"Veo 3.1","supportedGenerationMethods":["predictLongRunning"]}]}"""
        bed.server.enqueue(bed.json(list))
        bed.server.enqueue(bed.json(list))
        val veo = listOf(VeoModel("models/veo-3.1-generate-preview", "Veo 3.1"))

        assertEquals(CloudOutcome.Ok(veo), maker.models())
        assertEquals(CloudOutcome.Ok(veo), maker.models())
        assertEquals(1, bed.server.requestCount)

        storeNow += 25 * 60 * 60 * 1_000L
        assertEquals(CloudOutcome.Ok(veo), maker.models())
        assertEquals(2, bed.server.requestCount)
    }

    @Test
    fun anEmptyListIsReadAgain() = runBlocking<Unit> {
        bed.server.enqueue(bed.json("""{"models":[]}"""))
        bed.server.enqueue(bed.json("""{"models":[{"name":"models/veo-3.1-generate-preview","displayName":"Veo 3.1","supportedGenerationMethods":["predictLongRunning"]}]}"""))

        assertEquals(CloudOutcome.Ok(emptyList()), maker.models())
        assertEquals(CloudOutcome.Ok(listOf(VeoModel("models/veo-3.1-generate-preview", "Veo 3.1"))), maker.models())
        assertEquals(2, bed.server.requestCount, "a key with no Veo model may have one later")
    }

    private class TestWork(val dir: File) : CloudWork {
        private var next = 0
        var remembered: Pair<String, String>? = null
        override val jobId = "job1"

        override fun progress(fraction: Float?) = Unit

        override fun newFile(extension: String): File = File(dir, "job1-${++next}.$extension")

        override suspend fun remember(operation: String, model: String) {
            remembered = operation to model
        }
    }

    private companion object {
        val START = java.time.Instant.parse("2026-12-25T10:00:00Z").toEpochMilli()
        const val TICK = 100L
    }
}
