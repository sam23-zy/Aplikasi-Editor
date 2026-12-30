package com.frameflow.studio.core.ai.nano

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.frameflow.studio.core.ai.cloud.AiCloudPreferences
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * What this phone's Gemini Nano has shown it can't do. Kept with the AI settings, which stay on the
 * phone (they are not backed up), as it is true of this phone only.
 */
@Singleton
class NanoMemory @Inject constructor(@param:AiCloudPreferences private val store: DataStore<Preferences>) {
    /** True once Gemini Nano refused a picture here: Auto Edit can't use it, so it is not offered. */
    val refusesPictures: Flow<Boolean> = store.data
        .map { it[REFUSES_PICTURES] == true }
        .catch { if (it is IOException) emit(false) else throw it }
        .distinctUntilChanged()

    suspend fun rememberRefusesPictures() {
        store.edit { it[REFUSES_PICTURES] = true }
    }

    private companion object {
        val REFUSES_PICTURES = booleanPreferencesKey("nano_refuses_pictures")
    }
}
