package com.frameflow.studio.core.ai.cloud

import com.frameflow.studio.core.common.AppVersionName
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.CloudUse
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.runBlocking
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSink
import okio.buffer
import okio.sink

/** What a cloud call gives: its value, or the one error that stopped it. */
sealed interface CloudOutcome<out T> {
    data class Ok<T>(val value: T) : CloudOutcome<T>

    data class Failed(val error: CloudError) : CloudOutcome<Nothing>
}

/** A provider's answer: a 2xx with its body (or the file it was streamed to), or the error. */
sealed interface CloudReply {
    class Ok(val code: Int, val headers: Headers, val contentType: String?, val body: ByteArray, val file: File?) : CloudReply {
        fun text(): String = body.decodeToString()
    }

    data class Failed(val error: CloudError) : CloudReply
}

/** Sets the header [provider] reads its key from: a bearer token, or Gemini's `x-goog-api-key`. */
fun Request.Builder.keyed(provider: AiProviderId, key: String): Request.Builder = when (provider) {
    AiProviderId.GEMINI -> header("x-goog-api-key", key)
    AiProviderId.GROQ, AiProviderId.STABILITY -> header("Authorization", "Bearer $key")
}

/**
 * The one way the app talks to a provider. Before anything is sent it checks the network, the
 * key, consent, the monthly limit (for a request that [counts]) and that the request goes to the
 * provider's own host. Every failure becomes one [CloudError]; a request that counts is counted
 * once the provider accepts it, or, when it is counted as sent, once its last byte has gone (a
 * refusal then takes it back). Redirects are never followed, except by [download].
 */
@Singleton
class CloudHttp internal constructor(
    private val client: OkHttpClient,
    private val gate: CloudGate,
    private val keys: KeyVault,
    private val accounts: CloudAccounts?,
    private val network: NetworkCheck,
    val hosts: CloudHosts,
    private val clock: Clock,
) {
    @Inject
    constructor(
        @AppVersionName version: String,
        gate: CloudGate,
        keys: KeyVault,
        accounts: CloudAccounts,
        network: NetworkCheck,
        clock: Clock,
    ) : this(newClient(version), gate, keys, accounts, network, CloudHosts.PRODUCTION, clock)

    /** [path] (with any query) on [provider]'s host. */
    fun url(provider: AiProviderId, path: String): HttpUrl = hosts.base.getValue(provider).newBuilder()
        .encodedPath("/" + path.substringBefore('?').trimStart('/'))
        .encodedQuery(path.substringAfter('?', "").ifEmpty { null })
        .build()

    /**
     * Sends the request [build] makes with the key, for [use]. With [readTimeoutMillis], this one
     * request may wait that long between bytes of the answer; the shared client is unchanged.
     *
     * With [countWhenSent], a request that [counts] is counted as soon as its whole body has been
     * written, because the provider counts it from then even if no answer ever comes (Cancel, a
     * timeout, a dropped connection, the app closing); it is not counted again when answered, and a
     * refusal that does come back takes it back.
     */
    suspend fun send(
        provider: AiProviderId,
        counts: Boolean,
        use: CloudUse = CloudUse.GENERAL,
        readTimeoutMillis: Long? = null,
        countWhenSent: Boolean = false,
        build: (key: String) -> Request,
    ): CloudReply =
        call(provider, counts, countWhenSent, use, readTimeoutMillis, build) { response -> okReply(response, readUpTo(response.body, BODY_MAX) ?: throw AnswerTooLarge(), null) }

    /** Like [send], but a 2xx body that is not JSON is streamed into [target]. */
    suspend fun sendToFile(provider: AiProviderId, counts: Boolean, target: File, build: (key: String) -> Request): CloudReply =
        call(provider, counts, countWhenSent = false, CloudUse.GENERAL, null, build) { response ->
            if (isJson(response.body)) {
                okReply(response, readUpTo(response.body, BODY_MAX) ?: throw AnswerTooLarge(), null)
            } else {
                streamTo(response.body, target)
                okReply(response, ByteArray(0), target)
            }
        }

    /**
     * Downloads [url] into [target]. The key is sent only to [provider]'s own host; up to five
     * redirects are followed by hand, without any key, only to a download host. Never counted.
     */
    suspend fun download(provider: AiProviderId, url: String, target: File): CloudOutcome<File> {
        if (!network.isOnline()) return CloudOutcome.Failed(CloudError.NoInternet)
        gate.refusal(provider, counts = false)?.let { return CloudOutcome.Failed(it) }
        var current = url.toHttpUrlOrNull() ?: return CloudOutcome.Failed(CloudError.UnexpectedAnswer)
        var key: String? = null
        if (hosts.isOwnHost(provider, current)) {
            key = when (val read = keys.read(provider)) {
                is KeyRead.Key -> read.value
                KeyRead.Missing -> return CloudOutcome.Failed(CloudError.NoKey)
                KeyRead.Unreadable -> return CloudOutcome.Failed(CloudError.EnterKeyAgain)
            }
        } else if (!hosts.mayDownloadFrom(current)) {
            return CloudOutcome.Failed(CloudError.UnexpectedAnswer)
        }
        repeat(MAX_REDIRECTS + 1) {
            val request = Request.Builder().url(current).apply { key?.let { keyed(provider, it) } }.build()
            val step = try {
                client.newCall(request).await { response ->
                    when {
                        response.isRedirect -> Step.Redirect(response.header("Location"))
                        response.isSuccessful -> {
                            streamTo(response.body, target)
                            Step.Done
                        }
                        else -> refused(response)
                    }
                }
            } catch (e: IOException) {
                return CloudOutcome.Failed(CloudErrors.fromException(e))
            } catch (e: AnswerTooLarge) {
                return CloudOutcome.Failed(CloudError.UnexpectedAnswer)
            }
            when (step) {
                Step.Done -> return CloudOutcome.Ok(target)
                is Step.Refused -> return CloudOutcome.Failed(step.error(provider))
                is Step.Redirect -> {
                    val next = step.location?.let { current.resolve(it) }
                    if (next == null || !hosts.mayDownloadFrom(next)) return CloudOutcome.Failed(CloudError.UnexpectedAnswer)
                    current = next
                    key = null
                }
                is Step.Answer -> return CloudOutcome.Failed(CloudError.UnexpectedAnswer)
            }
        }
        return CloudOutcome.Failed(CloudError.UnexpectedAnswer)
    }

    private suspend fun call(
        provider: AiProviderId,
        counts: Boolean,
        countWhenSent: Boolean,
        use: CloudUse,
        readTimeoutMillis: Long?,
        build: (key: String) -> Request,
        onOk: (Response) -> CloudReply.Ok,
    ): CloudReply {
        if (!network.isOnline()) return CloudReply.Failed(CloudError.NoInternet)
        gate.refusal(provider, counts, use)?.let { return CloudReply.Failed(it) }
        val key = when (val read = keys.read(provider)) {
            is KeyRead.Key -> read.value
            KeyRead.Missing -> return CloudReply.Failed(CloudError.NoKey)
            KeyRead.Unreadable -> return CloudReply.Failed(CloudError.EnterKeyAgain)
        }
        val built = build(key)
        if (!hosts.isOwnHost(provider, built.url)) return CloudReply.Failed(CloudError.UnexpectedAnswer)
        // The month a request counted as sent was counted in, once its last byte has gone.
        val sentIn = AtomicReference<String?>(null)
        val body = built.body
        val request = if (counts && countWhenSent && accounts != null && body != null) {
            built.newBuilder().method(built.method, WhenSent(body) { sentIn.set(runBlocking { accounts.recordRequest(provider) }) }).build()
        } else {
            built
        }
        val caller = readTimeoutMillis?.let { client.newBuilder().readTimeout(it, TimeUnit.MILLISECONDS).build() } ?: client
        val step = try {
            caller.newCall(request).await { response -> if (response.isSuccessful) Step.Answer(onOk(response)) else refused(response) }
        } catch (e: IOException) {
            return CloudReply.Failed(CloudErrors.fromException(e))
        } catch (e: AnswerTooLarge) {
            return CloudReply.Failed(CloudError.UnexpectedAnswer)
        }
        return when (step) {
            is Step.Answer -> {
                if (counts && sentIn.get() == null) accounts?.recordRequest(provider)
                step.reply
            }
            is Step.Refused -> {
                // The provider answered that it would not do it: a request counted as sent is taken back.
                sentIn.get()?.let { month -> accounts?.forgetRequest(provider, month) }
                CloudReply.Failed(step.error(provider))
            }
            else -> CloudReply.Failed(CloudError.UnexpectedAnswer)
        }
    }

    /**
     * [body] as it is, telling [onSent] once, on OkHttp's thread, when all of it has been written
     * and flushed. A body cut off on the way (Cancel, a dropped connection) never tells it.
     */
    private class WhenSent(private val body: RequestBody, private val onSent: () -> Unit) : RequestBody() {
        private val told = AtomicBoolean(false)

        override fun contentType(): MediaType? = body.contentType()

        override fun contentLength(): Long = body.contentLength()

        override fun isOneShot(): Boolean = body.isOneShot()

        override fun isDuplex(): Boolean = body.isDuplex()

        override fun writeTo(sink: BufferedSink) {
            body.writeTo(sink)
            sink.flush()
            if (!told.compareAndSet(false, true)) return
            try {
                onSent()
            } catch (e: IOException) {
                // A count that couldn't be kept never fails a request that has gone.
            }
        }
    }

    private fun refused(response: Response) = Step.Refused(
        code = response.code,
        retryAfter = response.header("Retry-After"),
        body = readUpTo(response.body, ERROR_BODY_MAX)?.decodeToString(),
    )

    private fun okReply(response: Response, body: ByteArray, file: File?) =
        CloudReply.Ok(response.code, response.headers, response.body.contentType()?.toString(), body, file)

    private sealed interface Step {
        class Answer(val reply: CloudReply.Ok) : Step

        class Redirect(val location: String?) : Step

        data object Done : Step

        class Refused(val code: Int, val retryAfter: String?, val body: String?) : Step
    }

    private fun Step.Refused.error(provider: AiProviderId): CloudError =
        CloudErrors.fromHttp(provider, code, retryAfter, body, clock.nowMillis())

    /** A body past its cap: the provider's answer is not one this app understands. */
    private class AnswerTooLarge : Exception()

    companion object {
        private const val MAX_REDIRECTS = 5
        private const val BODY_MAX = 8L * 1024 * 1024
        private const val ERROR_BODY_MAX = 64L * 1024
        private const val FILE_MAX = 512L * 1024 * 1024
        private const val SEGMENT = 64L * 1024

        /** The client every cloud call uses: no cache, no automatic redirects, the app's user agent. */
        internal fun newClient(version: String, readTimeoutMillis: Long = 120_000): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(readTimeoutMillis, TimeUnit.MILLISECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .cache(null)
            .followRedirects(false)
            .followSslRedirects(false)
            .addInterceptor { chain ->
                chain.proceed(chain.request().newBuilder().header("User-Agent", "FRAMEFLOW-Studio/$version").build())
            }
            .build()

        private fun isJson(body: ResponseBody): Boolean = body.contentType()?.subtype?.endsWith("json") == true

        /** The whole body, or null when it is longer than [max]. */
        private fun readUpTo(body: ResponseBody, max: Long): ByteArray? {
            val source = body.source()
            val buffer = Buffer()
            while (source.read(buffer, SEGMENT) != -1L) {
                if (buffer.size > max) return null
            }
            return buffer.readByteArray()
        }

        /** Streams [body] into `<target>.part`, then moves it to [target]; the part never outlives a failure. */
        private fun streamTo(body: ResponseBody, target: File) {
            target.parentFile?.mkdirs()
            val part = File(target.path + ".part")
            try {
                var written = 0L
                part.sink().buffer().use { sink ->
                    val source = body.source()
                    while (true) {
                        val read = source.read(sink.buffer, SEGMENT)
                        if (read == -1L) break
                        written += read
                        if (written > FILE_MAX) throw AnswerTooLarge()
                        sink.emitCompleteSegments()
                    }
                }
                Files.move(part.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } catch (e: Throwable) {
                part.delete()
                throw e
            }
        }
    }
}
