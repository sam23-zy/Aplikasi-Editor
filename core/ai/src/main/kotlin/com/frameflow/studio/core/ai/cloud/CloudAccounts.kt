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
import com.frameflow.studio.core.model.ai.CloudUse
import com.frameflow.studio.core.model.ai.GroqModel
import com.frameflow.studio.core.model.ai.ProviderAccount
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Consent, monthly limits and requests counted, per provider, in the `ai_cloud` file. Consent is
 * kept per use (a provider's features, and Auto Edit on its own); the limit and the count are one
 * per provider, whatever the use. A month is the calendar month in the phone's time zone; a
 * request counts once the provider accepts it, or, for Auto Edit, once it has gone to the provider.
 */
@Singleton
class CloudAccounts internal constructor(
    private val store: DataStore<Preferences>,
    private val keys: KeyVault,
    private val clock: Clock,
    private val waits: CoroutineDispatcher = Dispatchers.Default,
    private val zone: () -> ZoneId,
) : CloudGate {
    @Inject
    constructor(@AiCloudPreferences store: DataStore<Preferences>, keys: KeyVault, clock: Clock) :
        this(store, keys, clock, zone = { ZoneId.systemDefault() })

    /** Counts are for the month now: a screen left open over midnight at a month's end shows the new month's. */
    val accounts: Flow<Map<AiProviderId, ProviderAccount>> = combine(store.data, keys.states, monthTicks()) { prefs, states, month ->
        AiProviderId.entries.associateWith { provider ->
            ProviderAccount(
                key = states.getValue(provider),
                allowed = prefs[allowedKey(provider)] == true,
                limit = prefs[limitKey(provider)],
                usedThisMonth = usedIn(prefs, provider, month),
                autoEditAllowed = prefs[autoEditAllowedKey(provider)] == true,
            )
        }
    }.distinctUntilChanged()

    val groqModel: Flow<GroqModel> = store.data
        .map { prefs -> GroqModel.entries.firstOrNull { it.name == prefs[GROQ_MODEL] } ?: GroqModel.TURBO }
        .distinctUntilChanged()

    override suspend fun refusal(provider: AiProviderId, counts: Boolean, use: CloudUse): CloudError? {
        when (keys.read(provider)) {
            KeyRead.Missing -> return CloudError.NoKey
            KeyRead.Unreadable -> return CloudError.EnterKeyAgain
            is KeyRead.Key -> Unit
        }
        val consent = consentKey(provider, use) ?: return null
        val prefs = store.data.first()
        if (prefs[consent] != true) return CloudError.NeedsConsent
        val limit = prefs[limitKey(provider)]
        if (counts && limit != null && usedIn(prefs, provider, currentMonth()) >= limit) {
            return CloudError.LimitReached(limit)
        }
        return null
    }

    override suspend fun allow(provider: AiProviderId, use: CloudUse) {
        val consent = consentKey(provider, use) ?: return
        store.edit { it[consent] = true }
    }

    suspend fun takeBack(provider: AiProviderId, use: CloudUse = CloudUse.GENERAL) {
        val consent = consentKey(provider, use) ?: return
        store.edit { it.remove(consent) }
    }

    /** [limit] requests a month, or no limit when null. */
    suspend fun setLimit(provider: AiProviderId, limit: Int?) {
        require(limit == null || limit > 0) { "A limit is at least one request" }
        store.edit { if (limit == null) it.remove(limitKey(provider)) else it[limitKey(provider)] = limit }
    }

    suspend fun setGroqModel(model: GroqModel) {
        store.edit { it[GROQ_MODEL] = model.name }
    }

    /**
     * One more request the provider accepted, or that has gone to it, this month; a new month
     * starts again at one. Gives the month it was counted in.
     */
    suspend fun recordRequest(provider: AiProviderId): String {
        val month = currentMonth()
        store.edit { prefs ->
            val used = usedIn(prefs, provider, month)
            prefs[monthKey(provider)] = month
            prefs[countKey(provider)] = used + 1
        }
        return month
    }

    /** Takes back a request counted in [month] that the provider then refused; a later month's count is left as it is. */
    suspend fun forgetRequest(provider: AiProviderId, month: String) {
        store.edit { prefs ->
            val used = usedIn(prefs, provider, month)
            if (used > 0) prefs[countKey(provider)] = used - 1
        }
    }

    private fun currentMonth(): String = CloudRules.usageMonth(clock.nowMillis(), zone())

    /**
     * The month now, then again one second after each month starts, and at least once an hour so
     * a clock or time zone changed by hand is seen within the hour. The timer runs apart from the
     * watcher, on [waits]: the watcher's dispatcher holds no timer that never ends, and stopping
     * the watch waits for nothing on another thread.
     */
    internal fun monthTicks(): Flow<String> = callbackFlow {
        send(currentMonth())
        val timer = CoroutineScope(waits).launch {
            while (true) {
                delay(untilNextLook())
                trySend(currentMonth())
            }
        }
        awaitClose { timer.cancel() }
    }.distinctUntilChanged()

    /** How long until one second after the next month starts, and never more than an hour. */
    private fun untilNextLook(): Long {
        val now = clock.nowMillis()
        val zone = zone()
        val nextMonth = YearMonth.from(Instant.ofEpochMilli(now).atZone(zone)).plusMonths(1)
            .atDay(1).atStartOfDay(zone).toInstant().toEpochMilli() + MONTH_TURN_MARGIN_MILLIS
        return (nextMonth - now).coerceIn(1, MAX_MONTH_CHECK_MILLIS)
    }

    private fun usedIn(prefs: Preferences, provider: AiProviderId, month: String): Int =
        if (prefs[monthKey(provider)] == month) prefs[countKey(provider)] ?: 0 else 0

    private fun allowedKey(provider: AiProviderId) = booleanPreferencesKey("${provider.name}_allowed")

    private fun autoEditAllowedKey(provider: AiProviderId) = booleanPreferencesKey("${provider.name}_auto_edit_allowed")

    /** The consent [use] needs; none for reading the model list, which only the key decides. */
    private fun consentKey(provider: AiProviderId, use: CloudUse) = when (use) {
        CloudUse.GENERAL -> allowedKey(provider)
        CloudUse.AUTO_EDIT -> autoEditAllowedKey(provider)
        CloudUse.MODEL_LIST -> null
    }

    private fun limitKey(provider: AiProviderId) = intPreferencesKey("${provider.name}_limit")

    private fun monthKey(provider: AiProviderId) = stringPreferencesKey("${provider.name}_month")

    private fun countKey(provider: AiProviderId) = intPreferencesKey("${provider.name}_count")

    private companion object {
        val GROQ_MODEL = stringPreferencesKey("groq_model")

        /** How long after a month starts it is read again, so the new month has surely begun. */
        const val MONTH_TURN_MARGIN_MILLIS = 1_000L

        /** The longest wait between two looks at the month. */
        const val MAX_MONTH_CHECK_MILLIS = 60L * 60 * 1_000
    }
}
