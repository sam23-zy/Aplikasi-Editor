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

/** The Gemini models Auto Edit may use, as last read (kept a day), and the one the person picked. */
@Singleton
class GeminiEditModelStore @Inject constructor(
    @AiCloudPreferences private val store: DataStore<Preferences>,
    private val clock: Clock,
) {
    /** The person's pick, or null to use the default. */
    val choice: Flow<String?> = store.data.map { it[CHOICE] }.distinctUntilChanged()

    /** The models last read, or none. */
    val models: Flow<List<GeminiModel>> = store.data.map { decode(it[MODELS]) }.distinctUntilChanged()

    /** Whether the list was read within the last day. */
    suspend fun fresh(): Boolean {
        val readAt = store.data.first()[READ_AT] ?: return false
        return clock.nowMillis() - readAt in 0..DAY_MILLIS
    }

    suspend fun save(models: List<GeminiModel>) {
        store.edit {
            it[MODELS] = Json.encodeToString(LIST, models)
            it[READ_AT] = clock.nowMillis()
        }
    }

    suspend fun choose(name: String) {
        store.edit { it[CHOICE] = name }
    }

    private companion object {
        const val DAY_MILLIS = 24 * 60 * 60 * 1000L
        val MODELS = stringPreferencesKey("gemini_edit_models")
        val READ_AT = longPreferencesKey("gemini_edit_models_at")
        val CHOICE = stringPreferencesKey("gemini_edit_choice")
        val LIST = ListSerializer(GeminiModel.serializer())

        fun decode(text: String?): List<GeminiModel> = try {
            text?.let { Json.decodeFromString(LIST, it) }.orEmpty()
        } catch (e: IllegalArgumentException) {
            emptyList()
        }
    }
}
