package com.frameflow.studio.core.ai.speech

import com.frameflow.studio.core.ai.engine.SpeechLanguage
import com.frameflow.studio.core.model.ai.EngineState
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

    /**
     * The language to listen in first, of [languages]: the app's language ([appLanguage], null
     * when the app follows the phone), else the [phone]'s, else the first that can run here; a
     * language not on this phone is never chosen. Null when none can run.
     */
    fun preferred(languages: List<SpeechLanguage>, appLanguage: String?, phone: Locale): String? {
        val usable = languages.filter { it.state != EngineState.UNAVAILABLE }.map { it.tag }
        val app = forAppLanguage(appLanguage)
        val phones = forAppLanguage(phone.language) ?: phone.toLanguageTag()
        return app?.takeIf { it in usable } ?: phones.takeIf { it in usable } ?: usable.firstOrNull()
    }

    /**
     * A language's name as the screen shows its words, [shownIn]: "Malay" in English, "Melayu" in
     * Malay; capitalised, as a list shows it, where the language writes it small.
     */
    fun name(tag: String, shownIn: Locale): String {
        val name = Locale.forLanguageTag(tag).getDisplayLanguage(shownIn).ifBlank { tag }
        return name.replaceFirstChar { if (it.isLowerCase()) it.titlecase(shownIn) else it.toString() }
    }

    /** Indonesian is "in" to older Java and "id" to newer. */
    private val OWN_LANGUAGES = setOf("en", "ms", "in", "id")
}
