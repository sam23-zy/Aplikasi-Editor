package com.frameflow.studio.core.ai.cloud

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.CloudRules
import com.frameflow.studio.core.model.ai.GroqModel
import com.frameflow.studio.core.model.ai.ProviderAccount
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * Consent, monthly limits and requests counted, per provider, in the `ai_cloud` file. A month is
 * the calendar month in the phone's time zone; a request counts once the provider accepts it.
 */
@Singleton
class CloudAccounts internal constructor(
    private val store: DataStore<Preferences>,
    private val keys: KeyVault,
    private val clock: Clock,
    private val zone: () -> ZoneId,
) : CloudGate {
    @Inject
    constructor(@AiCloudPreferences store: DataStore<Preferences>, keys: KeyVault, clock: Clock) :
        this(store, keys, clock, { ZoneId.systemDefault() })

    val accounts: Flow<Map<AiProviderId, ProviderAccount>> = combine(store.data, keys.states) { prefs, states ->
        val month = currentMonth()
        AiProviderId.entries.associateWith { provider ->
            ProviderAccount(
                key = states.getValue(provider),
                allowed = prefs[allowedKey(provider)] == true,
                limit = prefs[limitKey(provider)],
                usedThisMonth = usedIn(prefs, provider, month),
            )
        }
    }.distinctUntilChanged()

    val groqModel: Flow<GroqModel> = store.data
        .map { prefs -> GroqModel.entries.firstOrNull { it.name == prefs[GROQ_MODEL] } ?: GroqModel.TURBO }
        .distinctUntilChanged()

    override suspend fun refusal(provider: AiProviderId, counts: Boolean): CloudError? {
        when (keys.read(provider)) {
            KeyRead.Missing -> return CloudError.NoKey
            KeyRead.Unreadable -> return CloudError.EnterKeyAgain
            is KeyRead.Key -> Unit
        }
        val prefs = store.data.first()
        if (prefs[allowedKey(provider)] != true) return CloudError.NeedsConsent
        val limit = prefs[limitKey(provider)]
        if (counts && limit != null && usedIn(prefs, provider, currentMonth()) >= limit) {
            return CloudError.LimitReached(limit)
        }
        return null
    }

    override suspend fun allow(provider: AiProviderId) {
        store.edit { it[allowedKey(provider)] = true }
    }

    suspend fun takeBack(provider: AiProviderId) {
        store.edit { it.remove(allowedKey(provider)) }
    }

    /** [limit] requests a month, or no limit when null. */
    suspend fun setLimit(provider: AiProviderId, limit: Int?) {
        require(limit == null || limit > 0) { "A limit is at least one request" }
        store.edit { if (limit == null) it.remove(limitKey(provider)) else it[limitKey(provider)] = limit }
    }

    suspend fun setGroqModel(model: GroqModel) {
        store.edit { it[GROQ_MODEL] = model.name }
    }

    /** One more request the provider accepted this month; a new month starts again at one. */
    suspend fun recordRequest(provider: AiProviderId) {
        val month = currentMonth()
        store.edit { prefs ->
            val used = usedIn(prefs, provider, month)
            prefs[monthKey(provider)] = month
            prefs[countKey(provider)] = used + 1
        }
    }

    private fun currentMonth(): String = CloudRules.usageMonth(clock.nowMillis(), zone())

    private fun usedIn(prefs: Preferences, provider: AiProviderId, month: String): Int =
        if (prefs[monthKey(provider)] == month) prefs[countKey(provider)] ?: 0 else 0

    private fun allowedKey(provider: AiProviderId) = booleanPreferencesKey("${provider.name}_allowed")

    private fun limitKey(provider: AiProviderId) = intPreferencesKey("${provider.name}_limit")

    private fun monthKey(provider: AiProviderId) = stringPreferencesKey("${provider.name}_month")

    private fun countKey(provider: AiProviderId) = intPreferencesKey("${provider.name}_count")

    private companion object {
        val GROQ_MODEL = stringPreferencesKey("groq_model")
    }
}
