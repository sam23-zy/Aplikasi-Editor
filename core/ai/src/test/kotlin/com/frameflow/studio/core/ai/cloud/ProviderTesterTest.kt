package com.frameflow.studio.core.ai.cloud

import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ProviderTesterTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var bed: CloudBed
    private lateinit var tester: ProviderTester

    @Before
    fun setUp() {
        bed = CloudBed(folder.newFolder("stores"))
        tester = HttpProviderTester(bed.http, StabilityClient(bed.http, pollMillis = 10, maxWaitMillis = 1_000))
    }

    @After
    fun tearDown() = bed.close()

    @Test
    fun groqIsTestedWithTheModelsList() = runBlocking<Unit> {
        bed.server.enqueue(bed.json("""{"data":[]}"""))

        assertEquals(CloudOutcome.Ok(null), tester.test(AiProviderId.GROQ))

        val request = bed.server.takeRequest()
        assertEquals("/openai/v1/models", request.url.encodedPath)
        assertEquals("Bearer gsk_abcdefgh", request.headers["Authorization"])
    }

    @Test
    fun stabilityIsTestedWithItsCredits() = runBlocking<Unit> {
        bed.server.enqueue(bed.json("""{"credits":42.0}"""))
        assertEquals(CloudOutcome.Ok(42.0), tester.test(AiProviderId.STABILITY))
        assertEquals("/v1/user/balance", bed.server.takeRequest().url.encodedPath)
    }

    @Test
    fun geminiIsTestedWithOneModel() = runBlocking<Unit> {
        bed.server.enqueue(bed.json("""{"models":[]}"""))

        assertEquals(CloudOutcome.Ok(null), tester.test(AiProviderId.GEMINI))

        val request = bed.server.takeRequest()
        assertEquals("/v1beta/models", request.url.encodedPath)
        assertEquals("1", request.url.queryParameter("pageSize"))
        assertEquals("AIzaabcdefgh", request.headers["x-goog-api-key"])
    }

    @Test
    fun aTestNeedsConsentAndIsNeverCounted() = runBlocking<Unit> {
        bed.accounts.takeBack(AiProviderId.GROQ)
        assertEquals(CloudOutcome.Failed(CloudError.NeedsConsent), tester.test(AiProviderId.GROQ))
        assertEquals(0, bed.server.requestCount)

        bed.accounts.allow(AiProviderId.GROQ)
        bed.server.enqueue(bed.json("{}"))
        tester.test(AiProviderId.GROQ)
        assertEquals(0, bed.used(AiProviderId.GROQ))
    }

    @Test
    fun aRejectedKeyFailsTheTest() = runBlocking<Unit> {
        bed.server.enqueue(MockResponse.Builder().code(401).build())
        assertEquals(CloudOutcome.Failed(CloudError.KeyRejected), tester.test(AiProviderId.GROQ))
    }

    @Test
    fun aTestWithoutAKeySendsNothing() = runBlocking<Unit> {
        bed.vault.remove(AiProviderId.GEMINI)
        assertEquals(CloudOutcome.Failed(CloudError.NoKey), tester.test(AiProviderId.GEMINI))
        assertEquals(0, bed.server.requestCount)
    }
}
