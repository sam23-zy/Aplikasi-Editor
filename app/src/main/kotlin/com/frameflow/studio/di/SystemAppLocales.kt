package com.frameflow.studio.di

import android.content.res.Resources
import androidx.appcompat.app.AppCompatDelegate
import com.frameflow.studio.core.common.AppLocales
import java.util.Locale
import javax.inject.Inject

/**
 * The language chosen in Settings, through AppCompat, and the phone's own language. On Android 13
 * and later the process's default locale follows the app's language, so the phone's is read from
 * the system's own configuration.
 */
class SystemAppLocales @Inject constructor() : AppLocales {
    override val appLanguage: String?
        get() = AppCompatDelegate.getApplicationLocales().takeUnless { it.isEmpty }?.get(0)?.toLanguageTag()

    override val phone: Locale
        get() = Resources.getSystem().configuration.locales[0] ?: Locale.getDefault()
}
