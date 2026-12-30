package com.frameflow.studio.core.testing

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.frameflow.studio.core.ai.cloud.GeminiEditModelStore
import com.frameflow.studio.core.ai.cloud.KeyCipher
import com.frameflow.studio.core.ai.cloud.KeyVault
import com.frameflow.studio.core.ai.cloud.VeoModelStore
import com.frameflow.studio.core.common.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A preferences store kept in memory, one change at a time. */
class MemoryPreferences(initial: Preferences = emptyPreferences()) : DataStore<Preferences> {
    private val state = MutableStateFlow(initial)
    private val lock = Mutex()

    override val data: Flow<Preferences> = state

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences = lock.withLock {
        transform(state.value).toPreferences().also { state.value = it }
    }
}

/** A key vault in memory, sealed with [cipher]; it starts with no keys. */
fun testKeyVault(cipher: KeyCipher = FakeKeyCipher()): KeyVault = KeyVault(MemoryPreferences(), cipher, Dispatchers.Unconfined)

/** The Veo models list and pick, in memory, timed by [clock]; it starts with neither. */
fun testVeoModelStore(clock: Clock = Clock { 1_800_000_000_000L }): VeoModelStore = VeoModelStore(MemoryPreferences(), clock)

/** Auto Edit's Gemini models and choice, in memory, timed by [clock]; it starts with neither. */
fun testGeminiEditModelStore(clock: Clock = Clock { 1_800_000_000_000L }): GeminiEditModelStore = GeminiEditModelStore(MemoryPreferences(), clock)
