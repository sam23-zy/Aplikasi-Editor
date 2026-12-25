package com.frameflow.studio.core.ai.cloud

import com.frameflow.studio.core.model.ai.AiProviderId
import java.io.File
import kotlinx.coroutines.flow.first

/**
 * The cipher core:ai's own tests use: it "seals" by reversing the bytes, with a fixed IV, and
 * fails to open while [failOpen] is set. (core:testing's FakeKeyCipher does the same for the
 * modules above; core:testing itself depends on core:ai, so these tests keep their own.)
 */
internal class TestKeyCipher(var failOpen: Boolean = false) : KeyCipher {
    override fun seal(plain: ByteArray): SealedKey = SealedKey(ByteArray(12) { it.toByte() }, plain.reversedArray())

    override fun open(sealed: SealedKey): ByteArray? = if (failOpen) null else sealed.data.reversedArray()
}

/**
 * A MockWebServer standing in for all three providers, with real stores, a vault holding a key for
 * each provider and consent given to each. Close it after the test.
 */
internal class CloudBed(root: File) : java.io.Closeable {
    val server = mockwebserver3.MockWebServer().apply { start() }
    val cipher = TestKeyCipher()
    var online = true
    var nowMillis: Long = java.time.Instant.parse("2026-12-25T10:00:00Z").toEpochMilli()
    val clock = com.frameflow.studio.core.common.Clock { nowMillis }
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO + kotlinx.coroutines.SupervisorJob())
    val vault: KeyVault
    val accounts: CloudAccounts
    val hosts: CloudHosts
    val http: CloudHttp

    init {
        val keyStore = androidx.datastore.preferences.core.PreferenceDataStoreFactory.create(scope = scope) { File(root, "ai_keys.preferences_pb") }
        val cloudStore = androidx.datastore.preferences.core.PreferenceDataStoreFactory.create(scope = scope) { File(root, "ai_cloud.preferences_pb") }
        vault = KeyVault(keyStore, cipher, kotlinx.coroutines.Dispatchers.IO)
        accounts = CloudAccounts(cloudStore, vault, clock) { java.time.ZoneOffset.UTC }
        kotlinx.coroutines.runBlocking {
            vault.save(AiProviderId.GROQ, "gsk_abcdefgh")
            vault.save(AiProviderId.STABILITY, "sk-abcdefgh")
            vault.save(AiProviderId.GEMINI, "AIzaabcdefgh")
            AiProviderId.entries.forEach { accounts.allow(it) }
        }
        hosts = CloudHosts(AiProviderId.entries.associateWith { server.url("/") }, listOf(server.hostName), requireHttps = false)
        http = CloudHttp(CloudHttp.newClient("test"), accounts, vault, accounts, { online }, hosts, clock)
    }

    suspend fun used(provider: AiProviderId): Int =
        accounts.accounts.first().getValue(provider).usedThisMonth

    fun json(body: String, code: Int = 200): mockwebserver3.MockResponse =
        mockwebserver3.MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build()

    override fun close() {
        server.close()
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
    }
}
