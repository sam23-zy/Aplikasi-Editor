package com.frameflow.studio.core.ai.speech

import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.Test

class SpeechLanguagesTest {
    @Test
    fun threeBuiltInPlusThePhonesLanguage() {
        assertEquals(listOf("en-US", "ms-MY", "id-ID", "fr-FR"), SpeechLanguages.offered(Locale.forLanguageTag("fr-FR")))
        assertEquals(SpeechLanguages.BUILT_IN, SpeechLanguages.offered(Locale.forLanguageTag("ms-MY")))
        assertEquals(SpeechLanguages.BUILT_IN, SpeechLanguages.offered(Locale("in", "ID")))
        assertEquals(SpeechLanguages.BUILT_IN, SpeechLanguages.offered(Locale.forLanguageTag("en-GB")))
        assertEquals(SpeechLanguages.BUILT_IN, SpeechLanguages.offered(Locale.ROOT))
    }

    @Test
    fun appLanguagesMapToTags() {
        assertEquals("en-US", SpeechLanguages.forAppLanguage("en"))
        assertEquals("ms-MY", SpeechLanguages.forAppLanguage("ms"))
        assertEquals("id-ID", SpeechLanguages.forAppLanguage("in"))
        assertEquals("id-ID", SpeechLanguages.forAppLanguage("id"))
        assertEquals("ms-MY", SpeechLanguages.forAppLanguage("ms-MY"))
        assertNull(SpeechLanguages.forAppLanguage("fr"))
        assertNull(SpeechLanguages.forAppLanguage(null))
    }
}
