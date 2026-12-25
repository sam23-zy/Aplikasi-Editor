package com.frameflow.studio.core.ai.cloud

import com.frameflow.studio.core.model.ai.AiProviderId
import javax.inject.Inject
import okhttp3.Request

/** Checks a provider's saved key with one small request that costs nothing. */
interface ProviderTester {
    /** Stability answers with its credits left; the others with null. */
    suspend fun test(provider: AiProviderId): CloudOutcome<Double?>
}

/**
 * Tests through [CloudHttp] with `counts = false`: refused without consent or a key, never
 * counted against the month. Groq lists its models, Gemini one model, Stability its credits.
 */
class HttpProviderTester @Inject constructor(
    private val http: CloudHttp,
    private val stability: StabilityClient,
) : ProviderTester {
    override suspend fun test(provider: AiProviderId): CloudOutcome<Double?> = when (provider) {
        AiProviderId.STABILITY -> stability.credits()
        AiProviderId.GROQ -> listing(provider, GROQ_MODELS)
        AiProviderId.GEMINI -> listing(provider, GEMINI_ONE_MODEL)
    }

    private suspend fun listing(provider: AiProviderId, path: String): CloudOutcome<Double?> {
        val reply = http.send(provider, counts = false) { key ->
            Request.Builder().url(http.url(provider, path)).keyed(provider, key)
                .header("Accept", "application/json").get().build()
        }
        return when (reply) {
            is CloudReply.Failed -> CloudOutcome.Failed(reply.error)
            is CloudReply.Ok -> CloudOutcome.Ok(null)
        }
    }

    private companion object {
        const val GROQ_MODELS = "openai/v1/models"
        const val GEMINI_ONE_MODEL = "v1beta/models?pageSize=1"
    }
}
