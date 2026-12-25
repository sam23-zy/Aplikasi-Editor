package com.frameflow.studio.core.ai.speech

import java.util.Locale

/** The languages captions and speech to text offer. */
object SpeechLanguages {
    /** English, Malay and Indonesian: the app's own languages. */
    val BUILT_IN = listOf("en-US", "ms-MY", "id-ID")

    /** [BUILT_IN], and the phone's language when it is none of them. */
    fun offered(phone: Locale): List<String> {
        val language = phone.language
        val tag = phone.toLanguageTag()
        if (language.isEmpty() || tag == "und" || language in OWN_LANGUAGES) return BUILT_IN
        return BUILT_IN + tag
    }

    /** The built-in language that the app's language [appTag] speaks; null for any other. */
    fun forAppLanguage(appTag: String?): String? = when (appTag?.substringBefore('-')?.substringBefore('_')?.lowercase()) {
        "en" -> "en-US"
        "ms" -> "ms-MY"
        "in", "id" -> "id-ID"
        else -> null
    }

    /** Indonesian is "in" to older Java and "id" to newer. */
    private val OWN_LANGUAGES = setOf("en", "ms", "in", "id")
}
