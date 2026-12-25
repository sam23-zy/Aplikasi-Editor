package com.frameflow.studio.core.common

import java.util.Locale

/** The languages the app and the phone are set to, for the tools that listen and speak. */
interface AppLocales {
    /** The language chosen for the app in Settings, as a language tag; null while the app follows the phone. */
    val appLanguage: String?

    /** The phone's own language. */
    val phone: Locale
}
