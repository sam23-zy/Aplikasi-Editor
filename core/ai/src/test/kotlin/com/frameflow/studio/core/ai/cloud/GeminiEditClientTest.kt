package com.frameflow.studio.core.ai.cloud

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.autoedit.ai.AnswerSchema
import com.frameflow.studio.core.autoedit.ai.EditPrompt
import com.frameflow.studio.core.autoedit.ai.MediaKey
import com.frameflow.studio.core.autoedit.ai.Prompt
import com.frameflow.studio.core.autoedit.ai.PromptPart
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.CloudUse
import java.io.File
import java.io.RandomAccessFile
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GeminiEditClientTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var bed: CloudBed
    private lateinit var gemini: GeminiEditClient
    private val picture = MediaKey(1, 500_000)
    private val sound = MediaKey(2, null, sound = true)
    private lateinit var files: Map<MediaKey, File>

    @Before
    fun setUp() {
        bed = CloudBed(folder.newFolder("stores"))
        runBlocking { bed.accounts.allow(AiProviderId.GEMINI, CloudUse.AUTO_EDIT) }
        gemini = GeminiEditClient(bed.http)
        files = mapOf(
            picture to folder.newFile("c1-500000.jpg").apply { writeBytes(byteArrayOf(-1, -40, -1, -32, 1, 2, 3, 4)) },
            sound to folder.newFile("c2.aac").apply { writeBytes(byteArrayOf(-1, -15, 80, -128, 5, 6, 7)) },
        )
    }

    @After
    fun tearDown() = bed.close()

    private val prompt = Prompt(
        system = "You are a video editor.",
        parts = listOf(PromptPart.Text("Make the edit."), PromptPart.Media(picture), PromptPart.Media(sound)),
        schema = AnswerSchema.schema(),
    )

    private fun answer(text: String, finishReason: String = "STOP") =
        bed.json("""{"candidates":[{"content":{"role":"model","parts":[{"text":${Json.encodeToString(String.serializer(), text)}}]},"finishReason":"$finishReason"}]}""")

    private fun edit(
        prompt: Prompt = this.prompt,
        files: Map<MediaKey, File> = this.files,
        maxOutputTokens: Int = GeminiEditClient.MAX_OUTPUT_TOKENS,
        onSent: (Long, Long) -> Unit = { _, _ -> },
    ): CloudOutcome<String> = runBlocking { gemini.edit("models/gemini-x-flash", prompt, files, temperature = 0.9f, seed = 42, maxOutputTokens = maxOutputTokens, onSent = onSent) }

    private fun sentBody(): JsonObject = Json.parseToJsonElement(bed.server.takeRequest().body!!.utf8()).jsonObject

    @Test
    fun postsToTheModelWithTheKeyHeader() {
        bed.server.enqueue(answer("{}"))

        edit()

        val request = bed.server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/v1beta/models/gemini-x-flash:generateContent", request.url.encodedPath)
        assertEquals("AIzaabcdefgh", request.headers["x-goog-api-key"])
        assertNull(request.headers["Authorization"])
        assertEquals("application/json; charset=utf-8", request.headers["Content-Type"])
    }

    @Test
    fun partsGoInOrderWithTheirMediaTypes() {
        bed.server.enqueue(answer("{}"))

        edit()

        val body = sentBody()
        assertEquals("You are a video editor.", body["systemInstruction"]!!.jsonObject["parts"]!!.jsonArray.single().jsonObject["text"]!!.jsonPrimitive.content)
        val content = body["contents"]!!.jsonArray.single().jsonObject
        assertEquals("user", content["role"]!!.jsonPrimitive.content)
        val parts = content["parts"]!!.jsonArray.map { it.jsonObject }
        assertEquals("Make the edit.", parts[0]["text"]!!.jsonPrimitive.content)
        val jpeg = parts[1]["inlineData"]!!.jsonObject
        assertEquals("image/jpeg", jpeg["mimeType"]!!.jsonPrimitive.content)
        assertEquals(Base64.getEncoder().encodeToString(files.getValue(picture).readBytes()), jpeg["data"]!!.jsonPrimitive.content)
        val aac = parts[2]["inlineData"]!!.jsonObject
        assertEquals("audio/aac", aac["mimeType"]!!.jsonPrimitive.content)
        assertEquals(Base64.getEncoder().encodeToString(files.getValue(sound).readBytes()), aac["data"]!!.jsonPrimitive.content)
        assertEquals(3, parts.size)
    }

    @Test
    fun aMissingFileIsLeftOutWithItsLabel() {
        bed.server.enqueue(answer("{}"))
        val labelled = prompt.copy(
            parts = listOf(
                PromptPart.Text("Make the edit."),
                PromptPart.Text(EditPrompt.label(picture)),
                PromptPart.Media(picture),
                PromptPart.Text(EditPrompt.label(sound)),
                PromptPart.Media(sound),
            ),
        )

        edit(labelled, files = files - picture)

        val parts = sentBody()["contents"]!!.jsonArray.single().jsonObject["parts"]!!.jsonArray.map { it.jsonObject }
        assertEquals(listOf("Make the edit.", "[clip 2 · sound]"), parts.mapNotNull { it["text"]?.jsonPrimitive?.content })
        assertEquals(listOf("audio/aac"), parts.mapNotNull { it["inlineData"]?.jsonObject?.get("mimeType")?.jsonPrimitive?.content })
    }

    @Test
    fun bodyIsStreamedWithItsExactLength() {
        bed.server.enqueue(answer("{}"))
        val big = folder.newFile("c1-1500000.jpg").apply { writeBytes(ByteArray(1_000_003) { (it % 251).toByte() }) }
        val calls = mutableListOf<Pair<Long, Long>>()

        edit(files = files + (picture to big), onSent = { sent, total -> calls += sent to total })

        val request = bed.server.takeRequest()
        val length = request.headers["Content-Length"]!!.toLong()
        assertEquals(length, request.body!!.size.toLong())
        assertEquals(length to length, calls.last())
        assertEquals(calls.sortedBy { it.first }, calls)
        assertFalse(calls.any { it.second != length })
    }

    @Test
    fun aBodyOverTwentyMegabytesIsRefusedBeforeSending() {
        val first = folder.newFile("c1-1000000.jpg").also { RandomAccessFile(it, "rw").use { file -> file.setLength(7_550_000) } }
        val second = folder.newFile("c2-sound.aac").also { RandomAccessFile(it, "rw").use { file -> file.setLength(7_550_000) } }

        val outcome = edit(files = mapOf(picture to first, sound to second))

        assertEquals(CloudOutcome.Failed(CloudError.TooLarge), outcome)
        assertEquals(0, bed.server.requestCount)
    }

    @Test
    fun generationConfigAsksForJsonWithTheSchema() {
        bed.server.enqueue(answer("{}"))

        edit()

        val body = sentBody()
        val config = body["generationConfig"]!!.jsonObject
        assertEquals(0.9f, config["temperature"]!!.jsonPrimitive.float)
        assertEquals(42, config["seed"]!!.jsonPrimitive.int)
        assertEquals(32_768, config["maxOutputTokens"]!!.jsonPrimitive.int)
        assertEquals("application/json", config["responseMimeType"]!!.jsonPrimitive.content)
        assertEquals(prompt.schema, config["responseJsonSchema"])
        // Thinking is left to the model.
        assertNull(config["thinkingConfig"])
        assertEquals(setOf("systemInstruction", "contents", "generationConfig"), body.keys)
    }

    @Test
    fun aLowerOutputCapIsSentAsGiven() {
        bed.server.enqueue(answer("{}"))

        edit(maxOutputTokens = 8_192)

        assertEquals(8_192, sentBody()["generationConfig"]!!.jsonObject["maxOutputTokens"]!!.jsonPrimitive.int)
    }

    @Test
    fun thoughtPartsAreSkipped() {
        bed.server.enqueue(
            bed.json("""{"candidates":[{"content":{"parts":[{"text":"thinking…","thought":true},{"text":"{\"segments\":[]}"}]},"finishReason":"STOP"}]}"""),
        )

        assertEquals(CloudOutcome.Ok("{\"segments\":[]}"), edit())
    }

    @Test
    fun filteredAnswersAreContentFiltered() {
        for (reason in listOf("SAFETY", "PROHIBITED_CONTENT", "BLOCKLIST", "SPII")) {
            bed.server.enqueue(answer("{}", finishReason = reason))
            assertEquals(reason, CloudOutcome.Failed(CloudError.ContentFiltered), edit())
        }
        bed.server.enqueue(bed.json("""{"promptFeedback":{"blockReason":"OTHER"}}"""))
        assertEquals(CloudOutcome.Failed(CloudError.ContentFiltered), edit())
    }

    @Test
    fun cutShortAnswerIsUnexpected() {
        bed.server.enqueue(answer("{\"segm", finishReason = "MAX_TOKENS"))
        assertEquals(CloudOutcome.Failed(CloudError.UnexpectedAnswer), edit())
        bed.server.enqueue(bed.json("""{"candidates":[]}"""))
        assertEquals(CloudOutcome.Failed(CloudError.UnexpectedAnswer), edit())
        bed.server.enqueue(bed.json("""{"candidates":[{"content":{"parts":[{"text":"","thought":false}]},"finishReason":"STOP"}]}"""))
        assertEquals(CloudOutcome.Failed(CloudError.UnexpectedAnswer), edit())
        bed.server.enqueue(bed.json("not json"))
        assertEquals(CloudOutcome.Failed(CloudError.UnexpectedAnswer), edit())
    }

    @Test
    fun httpErrorsAreMapped() {
        bed.server.enqueue(MockResponse.Builder().code(429).addHeader("Retry-After", "30").body("{}").build())
        assertEquals(CloudOutcome.Failed(CloudError.TooManyRequests(30)), edit())
        bed.server.enqueue(bed.json("""{"error":{"code":400,"message":"API key not valid.","status":"INVALID_ARGUMENT","details":[{"reason":"API_KEY_INVALID"}]}}""", code = 400))
        assertEquals(CloudOutcome.Failed(CloudError.KeyRejected), edit())
        bed.server.enqueue(MockResponse.Builder().code(413).body("").build())
        assertEquals(CloudOutcome.Failed(CloudError.TooLarge), edit())
    }

    @Test
    fun editCountsAndAsksForAutoEditConsent() = runBlocking<Unit> {
        bed.server.enqueue(answer("{}"))

        assertEquals(CloudOutcome.Ok("{}"), edit())
        assertEquals(1, bed.used(AiProviderId.GEMINI))

        bed.accounts.takeBack(AiProviderId.GEMINI, CloudUse.AUTO_EDIT)
        assertEquals(CloudOutcome.Failed(CloudError.NeedsConsent), edit())
        assertEquals(1, bed.server.requestCount)
        assertEquals(1, bed.used(AiProviderId.GEMINI))
    }

    @Test
    fun anEditIsCountedOnceSentEvenIfItIsCancelledBeforeTheAnswer() = runBlocking<Unit> {
        // Google counts the request from the moment it has it, answered or not.
        bed.server.enqueue(answer("{}").newBuilder().headersDelay(5, TimeUnit.SECONDS).build())
        val job = launch(Dispatchers.IO) {
            gemini.edit("models/gemini-x-flash", prompt, files, temperature = 0.9f, seed = 42, onSent = { _, _ -> })
        }
        bed.server.takeRequest()
        job.cancelAndJoin()

        assertEquals(1, bed.used(AiProviderId.GEMINI))
    }

    @Test
    fun aModelNameThatIsNotAModelIsNeverSent() = runBlocking<Unit> {
        val outcome = gemini.edit("models/../files/x", prompt, files, temperature = 0.9f, seed = 1, onSent = { _, _ -> })

        assertEquals(CloudOutcome.Failed(CloudError.UnexpectedAnswer), outcome)
        assertEquals(0, bed.server.requestCount)
    }

    @Test
    fun modelsAreListedWithoutConsentOrCounting() = runBlocking<Unit> {
        bed.accounts.takeBack(AiProviderId.GEMINI)
        bed.accounts.takeBack(AiProviderId.GEMINI, CloudUse.AUTO_EDIT)
        bed.server.enqueue(
            bed.json(
                """{"models":[{"name":"models/gemini-x-flash","displayName":"Gemini X Flash","supportedGenerationMethods":["generateContent","countTokens"],"outputTokenLimit":65536},
                   {"name":"models/../x","displayName":"Not a model","supportedGenerationMethods":["generateContent"]}],"nextPageToken":"p2"}""",
            ),
        )
        bed.server.enqueue(bed.json("""{"models":[{"name":"models/gemini-y","displayName":"","supportedGenerationMethods":["generateContent"]}]}"""))

        val models = gemini.models()

        assertEquals(
            CloudOutcome.Ok(
                listOf(
                    ListedModel("models/gemini-x-flash", "Gemini X Flash", listOf("generateContent", "countTokens"), 65_536),
                    ListedModel("models/gemini-y", "gemini-y", listOf("generateContent"), null),
                ),
            ),
            models,
        )
        assertEquals("/v1beta/models", bed.server.takeRequest().url.encodedPath)
        assertEquals("p2", bed.server.takeRequest().url.queryParameter("pageToken"))
        assertEquals(0, bed.used(AiProviderId.GEMINI))
    }
}
