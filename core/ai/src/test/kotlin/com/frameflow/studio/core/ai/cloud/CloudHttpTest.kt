package com.frameflow.studio.core.ai.cloud

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.AiProviderId.GEMINI
import com.frameflow.studio.core.model.ai.AiProviderId.GROQ
import com.frameflow.studio.core.model.ai.AiProviderId.STABILITY
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.CloudUse
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CloudHttpTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val server = MockWebServer()
    private val cipher = TestKeyCipher()
    private val clock = Clock { Instant.parse("2026-12-25T10:00:00Z").toEpochMilli() }
    private var online = true
    private lateinit var tmp: File
    private lateinit var scope: CoroutineScope
    private lateinit var keys: KeyVault
    private lateinit var accounts: CloudAccounts
    private lateinit var http: CloudHttp
    private lateinit var quickHttp: CloudHttp

    @Before
    fun setUp() {
        server.start()
        tmp = folder.newFolder("out")
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val keyStore = PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "ai_keys.preferences_pb") }
        val cloudStore = PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "ai_cloud.preferences_pb") }
        keys = KeyVault(keyStore, cipher, Dispatchers.IO)
        accounts = CloudAccounts(cloudStore, keys, clock) { ZoneOffset.UTC }
        runBlocking {
            keys.save(GROQ, "gsk_abcdefgh")
            keys.save(STABILITY, "sk-abcdefgh")
            keys.save(GEMINI, "AIzaabcdefgh")
            AiProviderId.entries.forEach { accounts.allow(it) }
        }
        val hosts = CloudHosts(AiProviderId.entries.associateWith { server.url("/") }, listOf(server.hostName), requireHttps = false)
        http = CloudHttp(CloudHttp.newClient("0.6.1-test"), accounts, keys, accounts, { online }, hosts, clock)
        quickHttp = CloudHttp(CloudHttp.newClient("0.6.1-test", readTimeoutMillis = 200), accounts, keys, accounts, { online }, hosts, clock)
    }

    @After
    fun tearDown() {
        server.close()
        scope.cancel()
    }

    private fun ok(body: String) = MockResponse.Builder().code(200).addHeader("Content-Type", "application/json").body(body).build()

    private fun get(path: String, key: String) =
        Request.Builder().url(http.url(GROQ, path)).header("Authorization", "Bearer $key").build()

    @Test
    fun theUserAgentNamesOnlyTheApp() = runBlocking<Unit> {
        server.enqueue(ok("{}"))
        http.send(GROQ, counts = false) { key -> get("openai/v1/models", key) }
        assertEquals("FRAMEFLOW-Studio/0.6.1-test", server.takeRequest().headers["User-Agent"])
    }

    @Test
    fun theKeyGoesInTheProvidersHeader() = runBlocking<Unit> {
        server.enqueue(ok("{}"))
        server.enqueue(ok("{}"))
        http.send(GROQ, false) { key -> get("x", key) }
        assertEquals("Bearer gsk_abcdefgh", server.takeRequest().headers["Authorization"])
        http.send(GEMINI, false) { key ->
            Request.Builder().url(http.url(GEMINI, "v1beta/models?pageSize=1")).keyed(GEMINI, key).build()
        }
        val gemini = server.takeRequest()
        assertEquals("AIzaabcdefgh", gemini.headers["x-goog-api-key"])
        assertNull(gemini.headers["Authorization"])
        assertNull(gemini.url.queryParameter("key"))
        assertEquals("1", gemini.url.queryParameter("pageSize"))
        assertEquals("/v1beta/models", gemini.url.encodedPath)
    }

    @Test
    fun anOkAnswerCarriesItsBody() = runBlocking<Unit> {
        server.enqueue(ok("""{"data":[]}"""))
        val reply = http.send(GROQ, false) { get("openai/v1/models", it) }
        reply as CloudReply.Ok
        assertEquals(200, reply.code)
        assertEquals("""{"data":[]}""", reply.text())
        assertNull(reply.file)
    }

    @Test
    fun anotherHostIsNeverCalled() = runBlocking<Unit> {
        val reply = http.send(GROQ, false) { Request.Builder().url("http://example.invalid/x").build() }
        assertEquals(CloudReply.Failed(CloudError.UnexpectedAnswer), reply)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun plainHttpIsRefusedWhereHttpsIsRequired() = runBlocking<Unit> {
        val strict = CloudHttp(
            CloudHttp.newClient("0.6.1-test"), accounts, keys, accounts, { online },
            CloudHosts(AiProviderId.entries.associateWith { server.url("/") }, listOf(server.hostName), requireHttps = true), clock,
        )
        assertEquals(CloudReply.Failed(CloudError.UnexpectedAnswer), strict.send(GROQ, false) { get("x", it) })
        assertEquals(0, server.requestCount)
    }

    @Test
    fun offlineSendsNothing() = runBlocking<Unit> {
        online = false
        assertEquals(CloudReply.Failed(CloudError.NoInternet), http.send(GROQ, true) { get("x", it) })
        assertEquals(0, server.requestCount)
    }

    @Test
    fun anUnreadableKeySendsNothing() = runBlocking<Unit> {
        cipher.failOpen = true
        assertEquals(CloudReply.Failed(CloudError.EnterKeyAgain), http.send(GROQ, true) { get("x", it) })
        assertEquals(0, server.requestCount)
    }

    @Test
    fun withoutConsentNothingIsSent() = runBlocking<Unit> {
        accounts.takeBack(STABILITY)
        assertEquals(CloudReply.Failed(CloudError.NeedsConsent), http.send(STABILITY, false) { get("x", it) })
        assertEquals(0, server.requestCount)
    }

    @Test
    fun theLimitRefusesBeforeSending() = runBlocking<Unit> {
        accounts.setLimit(GROQ, 10)
        repeat(10) { accounts.recordRequest(GROQ) }
        assertEquals(CloudReply.Failed(CloudError.LimitReached(10)), http.send(GROQ, true) { get("x", it) })
        assertEquals(0, server.requestCount)
    }

    @Test
    fun onlyAcceptedRequestsAreCounted() = runBlocking<Unit> {
        server.enqueue(ok("{}"))
        server.enqueue(MockResponse.Builder().code(500).build())
        server.enqueue(ok("{}"))
        http.send(GROQ, true) { get("a", it) }
        http.send(GROQ, true) { get("b", it) }
        http.send(GROQ, false) { get("c", it) }
        assertEquals(1, accounts.accounts.first().getValue(GROQ).usedThisMonth)
    }

    private fun post(key: String) = Request.Builder().url(http.url(GEMINI, "edit")).keyed(GEMINI, key)
        .post("""{"parts":[]}""".toRequestBody("application/json".toMediaType())).build()

    private suspend fun used(provider: AiProviderId): Int = accounts.accounts.first().getValue(provider).usedThisMonth

    @Test
    fun aRequestCountedWhenSentIsCountedWhenItsAnswerTimesOut() = runBlocking<Unit> {
        server.enqueue(ok("{}").newBuilder().headersDelay(2, TimeUnit.SECONDS).build())
        assertEquals(CloudReply.Failed(CloudError.TimedOut), quickHttp.send(GEMINI, counts = true, countWhenSent = true) { post(it) })
        assertEquals(1, used(GEMINI))
    }

    @Test
    fun aRequestCountedWhenSentIsCountedWhenCancelledAfterSending() = runBlocking<Unit> {
        server.enqueue(ok("{}").newBuilder().headersDelay(5, TimeUnit.SECONDS).build())
        val job = launch(Dispatchers.IO) { http.send(GEMINI, counts = true, countWhenSent = true) { post(it) } }
        server.takeRequest() // the whole request has arrived
        job.cancelAndJoin()
        assertEquals(1, used(GEMINI))
    }

    @Test
    fun aRequestCountedWhenSentIsCountedOnceWhenAnswered() = runBlocking<Unit> {
        server.enqueue(ok("{}"))
        assertTrue(http.send(GEMINI, counts = true, countWhenSent = true) { post(it) } is CloudReply.Ok)
        assertEquals(1, used(GEMINI))
    }

    @Test
    fun aRefusalTakesBackARequestCountedWhenSent() = runBlocking<Unit> {
        server.enqueue(MockResponse.Builder().code(503).build())
        server.enqueue(MockResponse.Builder().code(429).build())
        http.send(GEMINI, counts = true, countWhenSent = true) { post(it) }
        http.send(GEMINI, counts = true, countWhenSent = true) { post(it) }
        assertEquals(0, used(GEMINI))
    }

    @Test
    fun aRequestCancelledWhileItsBodyIsWrittenIsNotCounted() = runBlocking<Unit> {
        server.enqueue(ok("{}"))
        val writing = CompletableDeferred<Unit>()
        val release = java.util.concurrent.CountDownLatch(1)
        val slow = object : RequestBody() {
            override fun contentType() = "application/json".toMediaType()

            override fun writeTo(sink: BufferedSink) {
                sink.writeUtf8("{\"parts\":")
                sink.flush()
                writing.complete(Unit)
                release.await()
                sink.writeUtf8("[]}")
            }
        }
        val job = launch(Dispatchers.IO) {
            http.send(GEMINI, counts = true, countWhenSent = true) { key -> Request.Builder().url(http.url(GEMINI, "edit")).keyed(GEMINI, key).post(slow).build() }
        }
        writing.await()
        job.cancel()
        delay(300) // the call is cancelled before the body's last bytes go
        release.countDown()
        job.join()
        assertEquals(0, used(GEMINI))
    }

    @Test
    fun tooManyRequestsCarriesRetryAfter() = runBlocking<Unit> {
        server.enqueue(MockResponse.Builder().code(429).addHeader("Retry-After", "12").build())
        assertEquals(CloudReply.Failed(CloudError.TooManyRequests(12)), http.send(GROQ, true) { get("x", it) })
    }

    @Test
    fun theProvidersWordsComeBack() = runBlocking<Unit> {
        server.enqueue(
            MockResponse.Builder().code(400).addHeader("Content-Type", "application/json")
                .body("""{"error":{"message":"file is empty"}}""").build(),
        )
        assertEquals(CloudReply.Failed(CloudError.ProviderMessage("file is empty")), http.send(GROQ, true) { get("x", it) })
    }

    @Test
    fun aRedirectIsNeverFollowedOnSend() = runBlocking<Unit> {
        server.enqueue(MockResponse.Builder().code(302).addHeader("Location", server.url("/elsewhere")).build())
        assertEquals(CloudReply.Failed(CloudError.UnexpectedAnswer), http.send(GROQ, true) { get("x", it) })
        assertEquals(1, server.requestCount)
    }

    @Test
    fun autoEditUseAsksTheGateForItsConsent() = runBlocking<Unit> {
        // Gemini is allowed for video only (set up above), not for Auto Edit.
        assertEquals(
            CloudReply.Failed(CloudError.NeedsConsent),
            http.send(GEMINI, counts = true, use = CloudUse.AUTO_EDIT) { key -> Request.Builder().url(http.url(GEMINI, "x")).keyed(GEMINI, key).build() },
        )
        assertEquals(0, server.requestCount)

        server.enqueue(ok("{}"))
        assertTrue(http.send(GEMINI, counts = true) { key -> Request.Builder().url(http.url(GEMINI, "x")).keyed(GEMINI, key).build() } is CloudReply.Ok)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun aLongerReadTimeoutLetsASlowAnswerThrough() = runBlocking<Unit> {
        val hosts = CloudHosts(AiProviderId.entries.associateWith { server.url("/") }, listOf(server.hostName), requireHttps = false)
        val slowHttp = CloudHttp(CloudHttp.newClient("test", readTimeoutMillis = 1_000), accounts, keys, accounts, { online }, hosts, clock)
        server.enqueue(ok("{}").newBuilder().bodyDelay(2, TimeUnit.SECONDS).build())
        server.enqueue(ok("{}").newBuilder().bodyDelay(2, TimeUnit.SECONDS).build())

        assertTrue(slowHttp.send(GROQ, false, readTimeoutMillis = 5_000) { get("x", it) } is CloudReply.Ok)
        assertEquals(CloudReply.Failed(CloudError.TimedOut), slowHttp.send(GROQ, false) { get("x", it) })
    }

    @Test
    fun aSlowAnswerTimesOut() = runBlocking<Unit> {
        server.enqueue(ok("{}").newBuilder().headersDelay(2, TimeUnit.SECONDS).build())
        assertEquals(CloudReply.Failed(CloudError.TimedOut), quickHttp.send(GROQ, false) { get("x", it) })
    }

    @Test
    fun aPictureIsStreamedToItsFile() = runBlocking<Unit> {
        server.enqueue(MockResponse.Builder().code(200).addHeader("Content-Type", "image/png").body("PNGDATA").build())
        val target = File(tmp, "out.png")
        val reply = http.sendToFile(STABILITY, true, target) { get("y", it) }
        reply as CloudReply.Ok
        assertEquals(target, reply.file)
        assertEquals("PNGDATA", target.readText())
        assertEquals(1, accounts.accounts.first().getValue(STABILITY).usedThisMonth)
    }

    @Test
    fun aJsonAnswerToAFileRequestIsKeptAsItsBody() = runBlocking<Unit> {
        server.enqueue(ok("""{"id":"abc"}"""))
        val target = File(tmp, "out.mp3")
        val reply = http.sendToFile(STABILITY, true, target) { get("y", it) }
        reply as CloudReply.Ok
        assertNull(reply.file)
        assertEquals("""{"id":"abc"}""", reply.text())
        assertFalse(target.exists())
    }

    @Test
    fun aDownloadFollowsARedirectWithoutTheKey() = runBlocking<Unit> {
        server.enqueue(MockResponse.Builder().code(302).addHeader("Location", server.url("/signed/video.mp4")).build())
        server.enqueue(MockResponse.Builder().code(200).addHeader("Content-Type", "video/mp4").body("MP4DATA").build())
        val target = File(tmp, "v.mp4")
        assertEquals(CloudOutcome.Ok(target), http.download(GEMINI, server.url("/v1beta/files/abc:download?alt=media").toString(), target))
        assertEquals("AIzaabcdefgh", server.takeRequest().headers["x-goog-api-key"])
        assertNull(server.takeRequest().headers["x-goog-api-key"])
        assertEquals("MP4DATA", target.readText())
        assertEquals(0, accounts.accounts.first().getValue(GEMINI).usedThisMonth)
    }

    @Test
    fun aRedirectToAnyOtherHostIsRefused() = runBlocking<Unit> {
        server.enqueue(MockResponse.Builder().code(302).addHeader("Location", "http://example.invalid/v.mp4").build())
        assertEquals(CloudOutcome.Failed(CloudError.UnexpectedAnswer), http.download(GEMINI, server.url("/f").toString(), File(tmp, "v.mp4")))
        assertEquals(1, server.requestCount)
        assertFalse(File(tmp, "v.mp4").exists())
    }

    @Test
    fun moreThanFiveRedirectsAreRefused() = runBlocking<Unit> {
        repeat(6) { server.enqueue(MockResponse.Builder().code(302).addHeader("Location", server.url("/hop$it")).build()) }
        assertEquals(CloudOutcome.Failed(CloudError.UnexpectedAnswer), http.download(GEMINI, server.url("/f").toString(), File(tmp, "v.mp4")))
        assertEquals(6, server.requestCount)
    }

    @Test
    fun cancellingStopsTheCallAndLeavesNoFile() = runBlocking<Unit> {
        server.enqueue(ok("x").newBuilder().bodyDelay(5, TimeUnit.SECONDS).setHeader("Content-Type", "image/png").build())
        val target = File(tmp, "out.png")
        val job = launch(Dispatchers.IO) { http.sendToFile(STABILITY, true, target) { get("y", it) } }
        delay(300)
        job.cancelAndJoin()
        assertFalse(target.exists())
        assertTrue(tmp.listFiles()!!.none { it.name.endsWith(".part") })
        assertEquals(0, accounts.accounts.first().getValue(STABILITY).usedThisMonth)
    }
}
