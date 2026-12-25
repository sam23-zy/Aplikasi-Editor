package com.frameflow.studio.core.ai.cloud

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** Keeps the job records as JSON under `jobs` in `ai_cloud`. A damaged list reads as empty. */
@Singleton
class DataStoreCloudJobStore @Inject constructor(@AiCloudPreferences private val store: DataStore<Preferences>) : CloudJobStore {
    override suspend fun load(): List<CloudJobRecord> {
        val text = store.data.first()[JOBS] ?: return emptyList()
        return try {
            JSON.decodeFromString(LIST, text)
        } catch (e: IllegalArgumentException) {
            emptyList()
        }
    }

    override suspend fun save(records: List<CloudJobRecord>) {
        store.edit { it[JOBS] = JSON.encodeToString(LIST, records) }
    }

    private companion object {
        val JOBS = stringPreferencesKey("jobs")
        val LIST = ListSerializer(CloudJobRecord.serializer())
        val JSON = Json { ignoreUnknownKeys = true }
    }
}
