package com.frameflow.studio.core.ai.voice

import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.engine.OfflineVoice
import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VoiceChoiceTest {
    private fun voice(name: String, tag: String, quality: Int = Voice.QUALITY_NORMAL, network: Boolean = false, features: Set<String> = emptySet()) =
        Voice(name, Locale.forLanguageTag(tag), quality, Voice.LATENCY_NORMAL, network, features)

    @Test
    fun onlyOfflineInstalledVoicesAreOffered() {
        val voices = listOf(
            voice("net", "en-US", network = true),
            voice("missing", "en-US", features = setOf(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)),
            voice("us-a", "en-US", quality = Voice.QUALITY_NORMAL),
            voice("us-b", "en-US", quality = Voice.QUALITY_HIGH),
            voice("my", "ms-MY"),
            voice("gb", "en-GB"),
        )

        val offered = VoiceChoice.offline(voices, display = Locale.US)

        assertEquals(
            listOf(
                OfflineVoice("gb", "en-GB", "English (United Kingdom) 1"),
                OfflineVoice("us-b", "en-US", "English (United States) 1"),
                OfflineVoice("us-a", "en-US", "English (United States) 2"),
                OfflineVoice("my", "ms-MY", "Malay (Malaysia) 1"),
            ),
            offered,
        )
    }

    @Test
    fun defaultFollowsAppThenPhoneThenEnglish() {
        val english = OfflineVoice("en", "en-US", "English 1")
        val malay = OfflineVoice("ms", "ms-MY", "Malay 1")
        val french = OfflineVoice("fr", "fr-FR", "French 1")
        val indonesian = OfflineVoice("id", "id-ID", "Indonesian 1")
        val voices = listOf(english, french, malay, indonesian)

        assertEquals(malay, VoiceChoice.default(voices, appLanguage = "ms", phone = Locale.FRANCE))
        assertEquals(indonesian, VoiceChoice.default(voices, appLanguage = "in", phone = Locale.FRANCE))
        assertEquals(french, VoiceChoice.default(voices, appLanguage = null, phone = Locale.FRANCE))
        assertEquals(english, VoiceChoice.default(voices, appLanguage = "de", phone = Locale.JAPAN))
        assertEquals(french, VoiceChoice.default(listOf(french, malay), appLanguage = "de", phone = Locale.JAPAN))
        assertNull(VoiceChoice.default(emptyList(), appLanguage = "en", phone = Locale.US))
    }

    @Test
    fun titlesAreTheFirstWords() {
        assertEquals("Welcome to our summer…", VoiceChoice.title("Welcome to our summer trip video"))
        assertEquals("Hello there", VoiceChoice.title("  Hello   there "))
        assertEquals("a".repeat(32) + "…", VoiceChoice.title("a".repeat(40)))
        assertEquals("One two three four", VoiceChoice.title("One two\nthree four"))
    }
}
