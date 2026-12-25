package com.frameflow.studio.core.testing

import com.frameflow.studio.core.common.AppLocales
import java.util.Locale

/** The app following an American English phone, unless [appLanguage] or [phone] say otherwise. */
class FakeAppLocales : AppLocales {
    override var appLanguage: String? = null
    override var phone: Locale = Locale.US
}
