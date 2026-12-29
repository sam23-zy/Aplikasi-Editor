package com.frameflow.studio.core.media.probe

import org.junit.Test
import kotlin.test.assertEquals

class SoundFormatsTest {

    @Test
    fun knownFormatsHaveTheirNamesAndOthersTheirSubtype() {
        assertEquals("AC-3", SoundFormats.displayName("audio/ac3"))
        assertEquals("E-AC-3", SoundFormats.displayName("audio/eac3"))
        assertEquals("E-AC-3", SoundFormats.displayName("audio/eac3-joc"))
        assertEquals("AC-4", SoundFormats.displayName("audio/ac4"))
        assertEquals("DTS", SoundFormats.displayName("audio/vnd.dts"))
        assertEquals("DTS-HD", SoundFormats.displayName("audio/vnd.dts.hd"))
        assertEquals("TrueHD", SoundFormats.displayName("audio/true-hd"))
        assertEquals("APE", SoundFormats.displayName("audio/x-ape"))
        assertEquals("FLAC", SoundFormats.displayName("audio/flac"))
    }
}
