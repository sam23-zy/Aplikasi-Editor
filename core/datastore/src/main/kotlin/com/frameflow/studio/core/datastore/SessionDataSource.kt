package com.frameflow.studio.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Which project the editor has open. It is set when a project opens and
 * cleared when it closes normally, so a value found at launch means the app
 * was closed while editing (killed, crashed or force-closed).
 */
class SessionDataSource @Inject constructor(
    @SessionPreferences private val dataStore: DataStore<Preferences>,
) {
    val activeEditorProjectId: Flow<String?> = dataStore.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { it[ACTIVE_EDITOR_PROJECT] }
        .distinctUntilChanged()

    suspend fun setActiveEditorProjectId(id: String?) {
        dataStore.edit { prefs ->
            if (id == null) prefs.remove(ACTIVE_EDITOR_PROJECT) else prefs[ACTIVE_EDITOR_PROJECT] = id
        }
    }

    private companion object {
        val ACTIVE_EDITOR_PROJECT = stringPreferencesKey("active_editor_project")
    }
}
