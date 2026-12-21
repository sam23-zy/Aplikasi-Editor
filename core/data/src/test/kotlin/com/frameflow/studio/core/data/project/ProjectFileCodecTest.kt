package com.frameflow.studio.core.data.project

import com.frameflow.studio.core.data.testDocument
import com.frameflow.studio.core.data.testVideo
import com.frameflow.studio.core.model.appendAssets
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import org.junit.Test

class ProjectFileCodecTest {
    @Test
    fun encodeThenDecode_returnsTheDocument() {
        val doc = testDocument().appendAssets(listOf(testVideo("v1")), 3_000_000, { "c1" }, 2_000)

        assertEquals(doc, ProjectFileCodec.decode(ProjectFileCodec.encode(doc, exportedAtMillis = 9_000)))
    }

    @Test
    fun fileName_replacesCharactersFileSystemsReject() {
        assertEquals("a_b_c.ffproj", ProjectFileCodec.fileNameFor("a/b:c"))
        assertEquals("Holiday 2026.ffproj", ProjectFileCodec.fileNameFor("  Holiday 2026  "))
        assertEquals("project.ffproj", ProjectFileCodec.fileNameFor("///"))
    }

    @Test
    fun decode_rejectsOtherFiles() {
        assertFailsWith<InvalidProjectFileException> { ProjectFileCodec.decode("""{"hello":"world"}""") }
        assertFailsWith<InvalidProjectFileException> { ProjectFileCodec.decode("not json") }
    }
}
