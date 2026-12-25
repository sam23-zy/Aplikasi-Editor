package com.frameflow.studio.core.ai.voice

import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import com.frameflow.studio.core.ai.engine.OfflineVoice
import java.text.Collator
import java.util.Locale

/** Which of the phone's voices are offered, which one is picked first, and what a voiceover is called. */
object VoiceChoice {
    private const val TITLE_WORDS = 4
    private const val TITLE_CHARS = 32
    private val WHITESPACE = Regex("\\s+")

    /** A voice that speaks without the internet and is installed. */
    internal fun isOffline(voice: Voice): Boolean =
        !voice.isNetworkConnectionRequired && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in voice.features.orEmpty()

    /**
     * The offline, installed [voices], by language name (as [display] writes it), then best quality,
     * then name; each is called "<language (country)> <n>", numbered within its language.
     */
    fun offline(voices: List<Voice>, display: Locale = Locale.getDefault()): List<OfflineVoice> {
        val collator = Collator.getInstance(display)
        val named = voices.filter(::isOffline)
            .map { it to languageName(it.locale, display) }
            .sortedWith(compareBy<Pair<Voice, String>, String>(collator) { it.second }.thenByDescending { it.first.quality }.thenBy { it.first.name })
        val counts = mutableMapOf<String, Int>()
        return named.map { (voice, language) ->
            val n = (counts[language] ?: 0) + 1
            counts[language] = n
            OfflineVoice(id = voice.name, languageTag = voice.locale.toLanguageTag(), displayName = "$language $n")
        }
    }

    /** The voice to start with: one in the app's language, else the phone's, else English, else the first. */
    fun default(voices: List<OfflineVoice>, appLanguage: String?, phone: Locale): OfflineVoice? {
        if (voices.isEmpty()) return null
        appLanguage?.takeIf { it.isNotBlank() }?.let { tag -> pick(voices, Locale.forLanguageTag(tag.replace('_', '-')))?.let { return it } }
        pick(voices, phone)?.let { return it }
        return voices.firstOrNull { languageOf(it.languageTag) == "en" } ?: voices.first()
    }

    /** A voiceover's name: its first four words, at most 32 characters, with an ellipsis when cut. */
    fun title(text: String): String {
        val words = text.trim().split(WHITESPACE).filter { it.isNotEmpty() }
        var title = words.take(TITLE_WORDS).joinToString(" ")
        var cut = words.size > TITLE_WORDS
        if (title.length > TITLE_CHARS) {
            // Never between the two halves of an emoji.
            val end = if (title[TITLE_CHARS - 1].isHighSurrogate()) TITLE_CHARS - 1 else TITLE_CHARS
            title = title.substring(0, end).trimEnd()
            cut = true
        }
        return if (cut) "$title…" else title
    }

    /** A voice in [wanted]'s language, one of its country first. */
    private fun pick(voices: List<OfflineVoice>, wanted: Locale): OfflineVoice? {
        val language = normal(wanted.language).ifEmpty { return null }
        val same = voices.filter { languageOf(it.languageTag) == language }
        return same.firstOrNull { wanted.country.isNotEmpty() && Locale.forLanguageTag(it.languageTag).country == wanted.country } ?: same.firstOrNull()
    }

    private fun languageName(locale: Locale, display: Locale): String =
        locale.getDisplayName(display).ifBlank { locale.toLanguageTag() }

    private fun languageOf(tag: String): String = normal(Locale.forLanguageTag(tag).language)

    /** Indonesian, Hebrew and Yiddish have old codes that older Java still gives. */
    private fun normal(language: String): String = when (language.lowercase(Locale.ROOT)) {
        "in" -> "id"
        "iw" -> "he"
        "ji" -> "yi"
        else -> language.lowercase(Locale.ROOT)
    }
}
