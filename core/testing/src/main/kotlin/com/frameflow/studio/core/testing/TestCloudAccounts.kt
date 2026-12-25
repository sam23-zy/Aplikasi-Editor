package com.frameflow.studio.core.testing

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.frameflow.studio.core.ai.cloud.CloudAccounts
import com.frameflow.studio.core.ai.cloud.KeyVault
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.model.ai.AiProviderId
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

/**
 * A real key vault and real cloud accounts over DataStores in [dir], sealed with [FakeKeyCipher].
 * Pass a scope on the test's own dispatcher (e.g. one with `UnconfinedTestDispatcher(testScheduler)`).
 */
class TestCloudAccounts(
    scope: CoroutineScope,
    dir: File,
    clock: Clock = Clock { 1_800_000_000_000L },
    io: CoroutineDispatcher = Dispatchers.Unconfined,
) {
    val cipher = FakeKeyCipher()
    val vault = KeyVault(PreferenceDataStoreFactory.create(scope = scope) { File(dir, "ai_keys.preferences_pb") }, cipher, io)
    val accounts = CloudAccounts(PreferenceDataStoreFactory.create(scope = scope) { File(dir, "ai_cloud.preferences_pb") }, vault, clock)

    /** Saves a good key for [provider] and allows sending to it. */
    suspend fun connect(provider: AiProviderId) {
        vault.save(provider, KEYS.getValue(provider))
        accounts.allow(provider)
    }

    companion object {
        val KEYS = mapOf(
            AiProviderId.GROQ to "gsk_abcdefgh",
            AiProviderId.STABILITY to "sk-abcdefgh",
            AiProviderId.GEMINI to "AIzaabcdefgh",
        )
    }
}
