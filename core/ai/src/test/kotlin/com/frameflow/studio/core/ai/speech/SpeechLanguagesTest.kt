package com.frameflow.studio.core.ai.speech

import com.frameflow.studio.core.ai.engine.SpeechLanguage
import com.frameflow.studio.core.model.ai.EngineState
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

    @Test
    fun languagesAreNamedInTheScreensLanguage() {
        assertEquals("Malay", SpeechLanguages.name("ms-MY", Locale.US))
        assertEquals("Indonesian", SpeechLanguages.name("id-ID", Locale.US))
        assertEquals("French", SpeechLanguages.name("fr-FR", Locale.US))
        assertEquals("Inggeris", SpeechLanguages.name("en-US", Locale.forLanguageTag("ms-MY")))
        assertEquals("Anglais", SpeechLanguages.name("en-US", Locale.FRANCE), "capitalised, where the language writes it small")
    }

    @Test
    fun theAppsLanguageComesFirstThenThePhonesThenAnyThatCanRun() {
        val languages = listOf(
            SpeechLanguage("en-US", EngineState.READY),
            SpeechLanguage("ms-MY", EngineState.DOWNLOADABLE),
            SpeechLanguage("id-ID", EngineState.UNAVAILABLE),
            SpeechLanguage("fr-FR", EngineState.DOWNLOADABLE),
        )
        val french = Locale.forLanguageTag("fr-FR")

        assertEquals("ms-MY", SpeechLanguages.preferred(languages, appLanguage = "ms", phone = french), "downloaded on the way")
        assertEquals("fr-FR", SpeechLanguages.preferred(languages, appLanguage = null, phone = french), "the app follows the phone")
        assertEquals("ms-MY", SpeechLanguages.preferred(languages, appLanguage = null, phone = Locale.forLanguageTag("ms-BN")))
        assertEquals("en-US", SpeechLanguages.preferred(languages, appLanguage = "in", phone = Locale.forLanguageTag("id-ID")), "Indonesian cannot run here")
        assertNull(SpeechLanguages.preferred(languages.map { it.copy(state = EngineState.UNAVAILABLE) }, appLanguage = "en", phone = Locale.US))
    }
}
