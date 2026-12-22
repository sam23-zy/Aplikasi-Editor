package com.frameflow.studio.feature.settings

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject

/** The languages FRAMEFLOW is translated into; [SYSTEM] follows the device. */
enum class AppLanguage(internal val tag: String?) {
    SYSTEM(null),
    ENGLISH("en"),
    MALAY("ms"),
    INDONESIAN("id"),
    ;

    internal companion object {
        /** Android names Indonesian "in" (its old code) or "id"; anything else is not ours. */
        fun of(languageCode: String?): AppLanguage = when (languageCode?.lowercase()) {
            "en" -> ENGLISH
            "ms" -> MALAY
            "in", "id" -> INDONESIAN
            else -> SYSTEM
        }
    }
}

/** Reads and sets the app's own language, which can differ from the device's. */
interface LanguageController {
    fun current(): AppLanguage

    fun apply(language: AppLanguage)
}

/**
 * Per-app language through AppCompat: Android 13+ keeps it in the system (and its settings
 * list it), older versions keep it in the app. Changing it recreates the screen in that language.
 */
class AppCompatLanguageController @Inject constructor() : LanguageController {
    override fun current(): AppLanguage {
        val locales = AppCompatDelegate.getApplicationLocales()
        return if (locales.isEmpty) AppLanguage.SYSTEM else AppLanguage.of(locales[0]?.language)
    }

    override fun apply(language: AppLanguage) {
        val locales = language.tag?.let(LocaleListCompat::forLanguageTags) ?: LocaleListCompat.getEmptyLocaleList()
        AppCompatDelegate.setApplicationLocales(locales)
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class SettingsBindingsModule {
    @Binds
    abstract fun languageController(impl: AppCompatLanguageController): LanguageController
}
