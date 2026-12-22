package com.frameflow.studio.feature.settings

import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.Test

class AppLanguageTest {
    @Test
    fun eachLanguageIsReadBackFromItsCode() {
        assertEquals(AppLanguage.ENGLISH, AppLanguage.of("en"))
        assertEquals(AppLanguage.MALAY, AppLanguage.of("ms"))
        assertEquals(AppLanguage.INDONESIAN, AppLanguage.of("id"))
    }

    @Test
    fun androidsOldCodeForIndonesianIsUnderstood() {
        // Android reports Indonesian as "in", whatever tag it was set with.
        assertEquals(AppLanguage.INDONESIAN, AppLanguage.of("in"))
    }

    @Test
    fun noLanguageOrOneWeDoNotHaveFollowsTheSystem() {
        assertEquals(AppLanguage.SYSTEM, AppLanguage.of(null))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.of("fr"))
    }

    @Test
    fun eachLanguageIsSetWithItsStandardTag() {
        assertNull(AppLanguage.SYSTEM.tag)
        assertEquals("en", AppLanguage.ENGLISH.tag)
        assertEquals("ms", AppLanguage.MALAY.tag)
        assertEquals("id", AppLanguage.INDONESIAN.tag)
    }
}
