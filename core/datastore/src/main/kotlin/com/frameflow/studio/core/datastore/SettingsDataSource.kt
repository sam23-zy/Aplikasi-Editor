package com.frameflow.studio.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.frameflow.studio.core.model.AppSettings
import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.ExportQuality
import com.frameflow.studio.core.model.PhotoFormat
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.ThemeMode
import com.frameflow.studio.core.model.VideoCodec
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** User preferences. Unknown or invalid stored values fall back to the defaults. */
class SettingsDataSource @Inject constructor(
    @SettingsPreferences private val dataStore: DataStore<Preferences>,
) {
    val settings: Flow<AppSettings> = dataStore.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { prefs ->
            val defaults = AppSettings()
            AppSettings(
                themeMode = enumOrNull<ThemeMode>(prefs[THEME]) ?: defaults.themeMode,
                defaultResolution = enumOrNull<ResolutionPreset>(prefs[RESOLUTION]) ?: defaults.defaultResolution,
                defaultFrameRate = prefs[FRAME_RATE]?.takeIf { it in AppSettings.FRAME_RATES }
                    ?: defaults.defaultFrameRate,
                defaultAspect = enumOrNull<AspectChoice>(prefs[ASPECT]) ?: defaults.defaultAspect,
                photoDurationMs = prefs[PHOTO_DURATION_MS]?.takeIf { it in AppSettings.PHOTO_DURATIONS_MS }
                    ?: defaults.photoDurationMs,
                exportCodec = enumOrNull<VideoCodec>(prefs[EXPORT_CODEC]) ?: defaults.exportCodec,
                exportQuality = enumOrNull<ExportQuality>(prefs[EXPORT_QUALITY]) ?: defaults.exportQuality,
                photoFormat = enumOrNull<PhotoFormat>(prefs[PHOTO_FORMAT]) ?: defaults.photoFormat,
                photoQuality = prefs[PHOTO_QUALITY]?.takeIf { it in AppSettings.PHOTO_QUALITIES } ?: defaults.photoQuality,
                hardwareEncoding = prefs[HARDWARE_ENCODING] ?: defaults.hardwareEncoding,
            )
        }
        .distinctUntilChanged()

    suspend fun setTheme(mode: ThemeMode) {
        dataStore.edit { it[THEME] = mode.name }
    }

    suspend fun setDefaultResolution(resolution: ResolutionPreset) {
        dataStore.edit { it[RESOLUTION] = resolution.name }
    }

    suspend fun setDefaultFrameRate(fps: Int) {
        require(fps in AppSettings.FRAME_RATES) { "Unsupported frame rate $fps" }
        dataStore.edit { it[FRAME_RATE] = fps }
    }

    suspend fun setDefaultAspect(aspect: AspectChoice) {
        dataStore.edit { it[ASPECT] = aspect.name }
    }

    suspend fun setPhotoDurationMs(durationMs: Long) {
        require(durationMs in AppSettings.PHOTO_DURATIONS_MS) { "Unsupported photo duration $durationMs" }
        dataStore.edit { it[PHOTO_DURATION_MS] = durationMs }
    }

    suspend fun setExportCodec(codec: VideoCodec) {
        dataStore.edit { it[EXPORT_CODEC] = codec.name }
    }

    suspend fun setExportQuality(quality: ExportQuality) {
        dataStore.edit { it[EXPORT_QUALITY] = quality.name }
    }

    suspend fun setPhotoFormat(format: PhotoFormat) {
        dataStore.edit { it[PHOTO_FORMAT] = format.name }
    }

    suspend fun setPhotoQuality(quality: Int) {
        require(quality in AppSettings.PHOTO_QUALITIES) { "Unsupported photo quality $quality" }
        dataStore.edit { it[PHOTO_QUALITY] = quality }
    }

    suspend fun setHardwareEncoding(on: Boolean) {
        dataStore.edit { it[HARDWARE_ENCODING] = on }
    }

    private companion object {
        val THEME = stringPreferencesKey("theme")
        val RESOLUTION = stringPreferencesKey("default_resolution")
        val FRAME_RATE = intPreferencesKey("default_frame_rate")
        val ASPECT = stringPreferencesKey("default_aspect")
        val PHOTO_DURATION_MS = longPreferencesKey("photo_duration_ms")
        val EXPORT_CODEC = stringPreferencesKey("export_codec")
        val EXPORT_QUALITY = stringPreferencesKey("export_quality")
        val PHOTO_FORMAT = stringPreferencesKey("photo_format")
        val PHOTO_QUALITY = intPreferencesKey("photo_quality")
        val HARDWARE_ENCODING = booleanPreferencesKey("hardware_encoding")

        inline fun <reified T : Enum<T>> enumOrNull(name: String?): T? =
            name?.let { stored -> enumValues<T>().firstOrNull { it.name == stored } }
    }
}
