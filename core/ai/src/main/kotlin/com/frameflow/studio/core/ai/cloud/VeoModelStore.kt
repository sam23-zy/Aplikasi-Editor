package com.frameflow.studio.core.ai.cloud

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.frameflow.studio.core.common.Clock
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** The Veo models last read from the Gemini API (kept a day), and the one the person picked. */
@Singleton
class VeoModelStore @Inject constructor(
    @AiCloudPreferences private val store: DataStore<Preferences>,
    private val clock: Clock,
) {
    /** The person's pick, or null to use the newest. */
    val choice: Flow<String?> = store.data.map { it[CHOICE] }.distinctUntilChanged()

    /** The list when it was read within the last day, else null. */
    suspend fun fresh(): List<VeoModel>? {
        val prefs = store.data.first()
        val readAt = prefs[READ_AT] ?: return null
        if (clock.nowMillis() - readAt !in 0..DAY_MILLIS) return null
        return try {
            prefs[MODELS]?.let { Json.decodeFromString(LIST, it) }
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    suspend fun save(models: List<VeoModel>) {
        store.edit {
            it[MODELS] = Json.encodeToString(LIST, models)
            it[READ_AT] = clock.nowMillis()
        }
    }

    suspend fun choose(name: String?) {
        store.edit { if (name == null) it.remove(CHOICE) else it[CHOICE] = name }
    }

    private companion object {
        const val DAY_MILLIS = 24 * 60 * 60 * 1000L
        val MODELS = stringPreferencesKey("veo_models")
        val READ_AT = longPreferencesKey("veo_models_at")
        val CHOICE = stringPreferencesKey("veo_choice")
        val LIST = ListSerializer(VeoModel.serializer())
    }
}
