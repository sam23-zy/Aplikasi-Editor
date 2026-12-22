package com.frameflow.studio.feature.settings

import kotlin.test.assertEquals
import org.junit.Test

/** Licence files are wrapped at about 70 columns; on a phone they read as paragraphs instead. */
class LicenceTextTest {
    @Test
    fun wrappedLinesJoinIntoParagraphs() {
        val text = """
            |Permission is hereby granted, free of charge, to any person obtaining a copy
            |of this software and associated documentation files (the "Software"), to deal
            |in the Software without restriction.
            |
            |THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
            |IMPLIED.
        """.trimMargin()

        assertEquals(
            "Permission is hereby granted, free of charge, to any person obtaining a copy of this software and " +
                "associated documentation files (the \"Software\"), to deal in the Software without restriction.\n\n" +
                "THE SOFTWARE IS PROVIDED \"AS IS\", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED.",
            reflow(text),
        )
    }

    @Test
    fun windowsLineEndingsAndRunsOfBlankLinesMakeOneBreak() {
        assertEquals("a b\n\nc", reflow("a\r\nb\r\n\r\n   \r\nc"))
    }

    @Test
    fun listItemsStartOnTheirOwnLine() {
        val text = """
            |met:
            |
            |    * Redistributions of source code must retain the above copyright
            |notice, this list of conditions and the following disclaimer.
            |    * Redistributions in binary form must reproduce the above
            |copyright notice.
        """.trimMargin()

        assertEquals(
            "met:\n\n" +
                "* Redistributions of source code must retain the above copyright notice, this list of conditions " +
                "and the following disclaimer.\n" +
                "* Redistributions in binary form must reproduce the above copyright notice.",
            reflow(text),
        )
    }

    @Test
    fun headingsKeepTheirOwnLine() {
        val text = """
            |PREAMBLE
            |The goals of the Open Font License (OFL) are to stimulate worldwide
            |development of collaborative font projects.
            |
            |DISCLAIMER
            |THE FONT SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND,
            |EXPRESS OR IMPLIED.
        """.trimMargin()

        assertEquals(
            "PREAMBLE\nThe goals of the Open Font License (OFL) are to stimulate worldwide development of " +
                "collaborative font projects.\n\n" +
                "DISCLAIMER\nTHE FONT SOFTWARE IS PROVIDED \"AS IS\", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED.",
            reflow(text),
        )
    }

    @Test
    fun ruleLinesBecomeParagraphBreaks() {
        val text = """
            |This license is copied below, and is also available with a FAQ.
            |-----------------------------------------------------------
            |SIL OPEN FONT LICENSE Version 1.1 - 26 February 2007
            |-----------------------------------------------------------
            |The goals of the Open Font License (OFL) are to stimulate worldwide
        """.trimMargin()

        assertEquals(
            "This license is copied below, and is also available with a FAQ.\n\n" +
                "SIL OPEN FONT LICENSE Version 1.1 - 26 February 2007\n\n" +
                "The goals of the Open Font License (OFL) are to stimulate worldwide",
            reflow(text),
        )
    }
}
