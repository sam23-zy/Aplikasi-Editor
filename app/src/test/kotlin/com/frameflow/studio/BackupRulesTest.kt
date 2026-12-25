package com.frameflow.studio

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Test

/** Cloud keys, consent, usage and waiting results stay on the phone: they are never backed up. */
class BackupRulesTest {
    @Test
    fun cloudFilesAreNeverBackedUp() = listOf("data_extraction_rules.xml", "backup_rules.xml").forEach { name ->
        val xml = File("src/main/res/xml/$name").readText()
        listOf("ai_keys", "ai_cloud", "ai-results").forEach { assertFalse("$name names $it", xml.contains(it)) }
        assertFalse("$name must not include the whole datastore folder", Regex("""path="datastore/?"""").containsMatchIn(xml))
        assertFalse("$name must not include every file", Regex("""domain="file" path="\.?/?"""").containsMatchIn(xml))
    }
}
