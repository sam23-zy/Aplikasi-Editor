package com.frameflow.studio.core.ai.cloud

import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CloudErrorsTest {
    @Test
    fun statusCodesMapToOneMessageEach() {
        val p = AiProviderId.GROQ
        assertEquals(CloudError.KeyRejected, CloudErrors.fromHttp(p, 401, null, null, 0))
        assertEquals(CloudError.KeyRejected, CloudErrors.fromHttp(p, 403, null, "{}", 0))
        assertEquals(CloudError.NoCredits, CloudErrors.fromHttp(p, 402, null, null, 0))
        assertEquals(CloudError.TooLarge, CloudErrors.fromHttp(p, 413, null, null, 0))
        assertEquals(CloudError.TooManyRequests(7), CloudErrors.fromHttp(p, 429, "7", null, 0))
        assertEquals(CloudError.TooManyRequests(null), CloudErrors.fromHttp(p, 429, null, null, 0))
        assertEquals(CloudError.ProviderTrouble, CloudErrors.fromHttp(p, 503, null, null, 0))
        assertEquals(CloudError.ProviderTrouble, CloudErrors.fromHttp(p, 500, null, "oops", 0))
        assertEquals(CloudError.UnexpectedAnswer, CloudErrors.fromHttp(p, 302, null, null, 0))
        assertEquals(
            CloudError.ProviderMessage("file is empty"),
            CloudErrors.fromHttp(p, 400, null, """{"error":{"message":"file is empty","type":"invalid_request_error"}}""", 0),
        )
    }

    @Test
    fun stabilityModerationIsAContentFilterNotABadKey() = assertEquals(
        CloudError.ContentFiltered,
        CloudErrors.fromHttp(AiProviderId.STABILITY, 403, null, """{"name":"content_moderation","errors":["flagged"]}""", 0),
    )

    @Test
    fun stabilityMessagesComeFromItsErrorsList() = assertEquals(
        CloudError.ProviderMessage("prompt: cannot be blank"),
        CloudErrors.fromHttp(AiProviderId.STABILITY, 400, null, """{"id":"x","name":"bad_request","errors":["prompt: cannot be blank"]}""", 0),
    )

    @Test
    fun geminiInvalidKeyComesAsFourHundred() = assertEquals(
        CloudError.KeyRejected,
        CloudErrors.fromHttp(
            AiProviderId.GEMINI,
            400,
            null,
            """{"error":{"code":400,"message":"API key not valid.","status":"INVALID_ARGUMENT","details":[{"reason":"API_KEY_INVALID"}]}}""",
            0,
        ),
    )

    @Test
    fun retryAfterReadsSecondsOrADate() {
        assertEquals(30, CloudErrors.retryAfterSeconds("30", 0))
        val now = Instant.parse("2026-12-25T10:00:00Z").toEpochMilli()
        assertEquals(90, CloudErrors.retryAfterSeconds("Fri, 25 Dec 2026 10:01:30 GMT", now))
        assertEquals(0, CloudErrors.retryAfterSeconds("Fri, 25 Dec 2026 09:00:00 GMT", now))
        assertNull(CloudErrors.retryAfterSeconds("soon", now))
        assertNull(CloudErrors.retryAfterSeconds(null, now))
    }

    @Test
    fun aMissingMessageIsUnexpected() =
        assertEquals(CloudError.UnexpectedAnswer, CloudErrors.fromHttp(AiProviderId.GROQ, 422, null, "<html>", 0))

    @Test
    fun exceptionsMapToTimeoutOrNoInternet() {
        assertEquals(CloudError.TimedOut, CloudErrors.fromException(SocketTimeoutException()))
        assertEquals(CloudError.TimedOut, CloudErrors.fromException(InterruptedIOException("timeout")))
        assertEquals(CloudError.NoInternet, CloudErrors.fromException(UnknownHostException("api.groq.com")))
    }

    @Test
    fun providerTextIsShortAndPlain() {
        assertEquals(300, CloudErrors.providerText("""{"message":"${"x".repeat(400)}"}""")!!.length)
        assertEquals("line one line two", CloudErrors.providerText("""{"message":"  line one\u0007 line two "}"""))
        assertNull(CloudErrors.providerText("not json"))
        assertNull(CloudErrors.providerText(null))
    }
}
