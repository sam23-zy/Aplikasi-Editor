package com.frameflow.studio.core.ai.cloud

import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.VideoAspect
import java.io.File
import java.util.Base64
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GeminiVideoClientTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var bed: CloudBed
    private lateinit var gemini: GeminiVideoClient
    private val jpeg = byteArrayOf(-1, -40, -1, 0, 1, 2, 3)

    @Before
    fun setUp() {
        bed = CloudBed(folder.newFolder("stores"))
        gemini = GeminiVideoClient(bed.http)
    }

    @After
    fun tearDown() = bed.close()

    @Test
    fun theRequestCarriesTheDocumentedFields() = runBlocking<Unit> {
        bed.server.enqueue(bed.json("""{"name":"models/veo-3.1-generate-preview/operations/op1"}"""))

        val op = gemini.start("models/veo-3.1-generate-preview", "a red kite", jpeg, VideoAspect.TALL, 6)

        assertEquals(CloudOutcome.Ok("models/veo-3.1-generate-preview/operations/op1"), op)
        val request = bed.server.takeRequest()
        val sent = Json.parseToJsonElement(request.body!!.utf8()).jsonObject
        assertEquals("POST", request.method)
        assertEquals("/v1beta/models/veo-3.1-generate-preview:predictLongRunning", request.url.encodedPath)
        assertEquals("AIzaabcdefgh", request.headers["x-goog-api-key"])
        assertNull(request.headers["Authorization"])
        assertTrue(request.headers["Content-Type"]!!.startsWith("application/json"))
        val instance = sent["instances"]!!.jsonArray.single().jsonObject
        assertEquals("a red kite", instance["prompt"]!!.jsonPrimitive.content)
        assertEquals(Base64.getEncoder().encodeToString(jpeg), instance["image"]!!.jsonObject["bytesBase64Encoded"]!!.jsonPrimitive.content)
        assertEquals("image/jpeg", instance["image"]!!.jsonObject["mimeType"]!!.jsonPrimitive.content)
        assertEquals("9:16", sent["parameters"]!!.jsonObject["aspectRatio"]!!.jsonPrimitive.content)
        assertEquals(6, sent["parameters"]!!.jsonObject["durationSeconds"]!!.jsonPrimitive.int)
    }

    @Test
    fun withoutAPhotoNoImageIsSent() = runBlocking<Unit> {
        bed.server.enqueue(bed.json("""{"name":"op"}"""))

        gemini.start("models/veo-x", "waves", null, VideoAspect.WIDE, 8)

        val body = bed.server.takeRequest().body!!.utf8()
        assertFalse(body.contains("image"))
        assertEquals("16:9", Json.parseToJsonElement(body).jsonObject["parameters"]!!.jsonObject["aspectRatio"]!!.jsonPrimitive.content)
    }

    @Test
    fun aModelNameThatIsNotAModelIsNeverCalled() = runBlocking<Unit> {
        assertEquals(CloudOutcome.Failed(CloudError.UnexpectedAnswer), gemini.start("models/../files/x", "a", null, VideoAspect.WIDE, 4))
        assertEquals(CloudOutcome.Failed(CloudError.UnexpectedAnswer), gemini.check("op?x=1"))
        assertEquals(0, bed.server.requestCount)
    }

    @Test
    fun checksReadRunningDoneFilteredAndErrors() = runBlocking<Unit> {
        bed.server.enqueue(bed.json("""{"name":"op","done":false}"""))
        bed.server.enqueue(bed.json("""{"done":true,"response":{"generateVideoResponse":{"generatedSamples":[{"video":{"uri":"https://generativelanguage.googleapis.com/v1beta/files/f1:download?alt=media"}}]}}}"""))
        bed.server.enqueue(bed.json("""{"done":true,"response":{"generateVideoResponse":{"raiMediaFilteredCount":1,"raiMediaFilteredReasons":["x"]}}}"""))
        bed.server.enqueue(bed.json("""{"done":true,"error":{"code":3,"message":"Unsupported aspect"}}"""))
        bed.server.enqueue(bed.json("""{"done":true,"response":{}}"""))
        bed.server.enqueue(bed.json("""{"name":"op"}"""))

        assertEquals(CloudOutcome.Ok(VeoCheck.Running), gemini.check("models/veo-x/operations/op"))
        assertEquals(
            CloudOutcome.Ok(VeoCheck.Done("https://generativelanguage.googleapis.com/v1beta/files/f1:download?alt=media")),
            gemini.check("models/veo-x/operations/op"),
        )
        assertEquals(CloudOutcome.Ok(VeoCheck.Filtered), gemini.check("models/veo-x/operations/op"))
        assertEquals(CloudOutcome.Ok(VeoCheck.Failed("Unsupported aspect")), gemini.check("models/veo-x/operations/op"))
        assertEquals(CloudOutcome.Ok(VeoCheck.Failed("")), gemini.check("models/veo-x/operations/op"))
        assertEquals(CloudOutcome.Ok(VeoCheck.Running), gemini.check("models/veo-x/operations/op"))
        val request = bed.server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/v1beta/models/veo-x/operations/op", request.url.encodedPath)
    }

    @Test
    fun startIsCountedAndChecksAreNot() = runBlocking<Unit> {
        bed.server.enqueue(bed.json("""{"name":"op"}"""))
        repeat(2) { bed.server.enqueue(bed.json("""{"done":false}""")) }

        gemini.start("models/veo-x", "a", null, VideoAspect.WIDE, 4)
        gemini.check("op")
        gemini.check("op")

        assertEquals(1, bed.used(AiProviderId.GEMINI))
    }

    @Test
    fun aRefusedStartSaysWhy() = runBlocking<Unit> {
        bed.server.enqueue(bed.json("""{"error":{"code":400,"message":"API key not valid.","status":"INVALID_ARGUMENT","details":[{"reason":"API_KEY_INVALID"}]}}""", code = 400))
        assertEquals(CloudOutcome.Failed(CloudError.KeyRejected), gemini.start("models/veo-x", "a", null, VideoAspect.WIDE, 4))
    }

    @Test
    fun theModelsListKeepsVeoModelsThatRunLong() = runBlocking<Unit> {
        bed.server.enqueue(
            bed.json(
                """{"models":[
                {"name":"models/gemini-2.5-flash","displayName":"Gemini","supportedGenerationMethods":["generateContent"]},
                {"name":"models/veo-2.0-generate-001","displayName":"Veo 2","supportedGenerationMethods":["predictLongRunning"]},
                {"name":"models/veo-3.1-fast-generate-preview","displayName":"Veo 3.1 Fast","supportedGenerationMethods":["predictLongRunning"]},
                {"name":"models/veo-3.1-generate-preview","displayName":"Veo 3.1","supportedGenerationMethods":["predictLongRunning"]},
                {"name":"models/veo-9-image","displayName":"Not a video model","supportedGenerationMethods":["generateContent"]}]}""",
            ),
        )

        val models = (gemini.models() as CloudOutcome.Ok).value

        assertEquals(3, models.size)
        assertEquals(VeoModel("models/veo-2.0-generate-001", "Veo 2"), models.first())
        assertEquals("models/veo-3.1-generate-preview", VeoModels.newest(models)!!.name)
        val request = bed.server.takeRequest()
        assertEquals("/v1beta/models", request.url.encodedPath)
        assertEquals("1000", request.url.queryParameter("pageSize"))
        assertEquals(0, bed.used(AiProviderId.GEMINI))
    }

    @Test
    fun theModelsListFollowsItsPages() = runBlocking<Unit> {
        bed.server.enqueue(bed.json("""{"models":[{"name":"models/veo-2.0-generate-001","displayName":"Veo 2","supportedGenerationMethods":["predictLongRunning"]}],"nextPageToken":"p 2"}"""))
        bed.server.enqueue(bed.json("""{"models":[{"name":"models/veo-3.0-generate-001","displayName":"Veo 3","supportedGenerationMethods":["predictLongRunning"]}]}"""))

        val models = (gemini.models() as CloudOutcome.Ok).value

        assertEquals(listOf("models/veo-2.0-generate-001", "models/veo-3.0-generate-001"), models.map { it.name })
        bed.server.takeRequest()
        assertEquals("p 2", bed.server.takeRequest().url.queryParameter("pageToken"))
    }

    @Test
    fun theModelsListStopsAfterFivePages() = runBlocking<Unit> {
        repeat(6) { bed.server.enqueue(bed.json("""{"models":[],"nextPageToken":"more"}""")) }

        assertEquals(CloudOutcome.Ok(emptyList<VeoModel>()), gemini.models())
        assertEquals(5, bed.server.requestCount)
    }

    @Test
    fun theVideoIsDownloadedWithTheKeyFromTheProvidersHost() = runBlocking<Unit> {
        bed.server.enqueue(MockResponse.Builder().code(200).addHeader("Content-Type", "video/mp4").body("MP4").build())
        val out = File(folder.root, "v.mp4")

        assertEquals(CloudOutcome.Ok(out), gemini.download(bed.server.url("/v1beta/files/f1:download?alt=media").toString(), out))

        assertEquals("MP4", out.readText())
        assertEquals("AIzaabcdefgh", bed.server.takeRequest().headers["x-goog-api-key"])
    }
}
