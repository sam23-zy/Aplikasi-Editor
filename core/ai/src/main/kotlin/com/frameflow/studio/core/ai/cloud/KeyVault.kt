package com.frameflow.studio.core.ai.cloud

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudRules
import com.frameflow.studio.core.model.ai.KeyState
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** What reading a provider's key gives. A [Key] never prints its value. */
sealed interface KeyRead {
    class Key(val value: String) : KeyRead {
        override fun equals(other: Any?): Boolean = other is Key && other.value == value

        override fun hashCode(): Int = value.hashCode()

        override fun toString(): String = "Key(hidden)"
    }

    data object Missing : KeyRead

    data object Unreadable : KeyRead
}

/**
 * The person's API keys, one per provider, sealed by [cipher] and kept as two base64 values
 * (`<PROVIDER>_iv` and `<PROVIDER>_data`) in the `ai_keys` file, which is never backed up.
 */
@Singleton
class KeyVault @Inject constructor(
    @AiKeysPreferences private val store: DataStore<Preferences>,
    private val cipher: KeyCipher,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    /** Each provider's key state; a saved key that cannot be opened is [KeyState.ENTER_AGAIN]. */
    val states: Flow<Map<AiProviderId, KeyState>> = store.data
        .map { prefs -> AiProviderId.entries.associateWith { stateOf(prefs, it) } }
        .flowOn(io)
        .distinctUntilChanged()

    /** Trims [key] and saves it when it keeps the key rule; false, with nothing written, otherwise. */
    suspend fun save(provider: AiProviderId, key: String): Boolean {
        val trimmed = key.trim()
        if (!CloudRules.isValidKey(trimmed)) return false
        val sealed = withContext(io) {
            val plain = trimmed.encodeToByteArray()
            try {
                cipher.seal(plain)
            } catch (e: Exception) {
                null
            } finally {
                plain.fill(0)
            }
        } ?: return false
        store.edit {
            it[ivKey(provider)] = encoder.encodeToString(sealed.iv)
            it[dataKey(provider)] = encoder.encodeToString(sealed.data)
        }
        return true
    }

    suspend fun remove(provider: AiProviderId) {
        store.edit {
            it.remove(ivKey(provider))
            it.remove(dataKey(provider))
        }
    }

    suspend fun read(provider: AiProviderId): KeyRead {
        val prefs = store.data.first()
        if (!hasEntry(prefs, provider)) return KeyRead.Missing
        val sealed = sealedOf(prefs, provider) ?: return KeyRead.Unreadable
        return withContext(io) { openKey(sealed) }?.let { KeyRead.Key(it) } ?: KeyRead.Unreadable
    }

    private fun stateOf(prefs: Preferences, provider: AiProviderId): KeyState = when {
        !hasEntry(prefs, provider) -> KeyState.NOT_SET
        sealedOf(prefs, provider)?.let(::openKey) != null -> KeyState.SAVED
        else -> KeyState.ENTER_AGAIN
    }

    private fun openKey(sealed: SealedKey): String? {
        val plain = cipher.open(sealed) ?: return null
        return try {
            plain.decodeToString().takeIf(CloudRules::isValidKey)
        } finally {
            plain.fill(0)
        }
    }

    private fun hasEntry(prefs: Preferences, provider: AiProviderId): Boolean =
        prefs[ivKey(provider)] != null || prefs[dataKey(provider)] != null

    private fun sealedOf(prefs: Preferences, provider: AiProviderId): SealedKey? {
        val iv = prefs[ivKey(provider)] ?: return null
        val data = prefs[dataKey(provider)] ?: return null
        return try {
            SealedKey(decoder.decode(iv), decoder.decode(data))
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    private fun ivKey(provider: AiProviderId) = stringPreferencesKey("${provider.name}_iv")

    private fun dataKey(provider: AiProviderId) = stringPreferencesKey("${provider.name}_data")

    private companion object {
        val encoder: Base64.Encoder = Base64.getEncoder()
        val decoder: Base64.Decoder = Base64.getDecoder()
    }
}
