package com.frameflow.studio.feature.editor.captions

import com.frameflow.studio.feature.editor.srtFileName
import kotlin.test.assertEquals
import org.junit.Test

class SrtFileNameTest {
    @Test
    fun theProjectNameIsOffered() {
        assertEquals("Trip to Bali.srt", srtFileName("Trip to Bali"))
    }

    @Test
    fun whatFileNamesCannotHoldIsReplaced() {
        assertEquals("a_b_c__d_e.srt", srtFileName("a/b:c*?d\ne"))
        assertEquals("hidden.srt", srtFileName("..hidden"), "a leading dot would hide the file")
    }

    @Test
    fun aNameWithNothingLeftIsCaptions() {
        assertEquals("captions.srt", srtFileName("   "))
        assertEquals("captions.srt", srtFileName("..."))
    }

    @Test
    fun longNamesAreCut() {
        assertEquals("x".repeat(100) + ".srt", srtFileName("x".repeat(150)))
    }
}
