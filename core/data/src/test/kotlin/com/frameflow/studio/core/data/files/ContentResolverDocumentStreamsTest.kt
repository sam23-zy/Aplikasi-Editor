package com.frameflow.studio.core.data.files

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ContentResolverDocumentStreamsTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val streams = ContentResolverDocumentStreams(ApplicationProvider.getApplicationContext(), Dispatchers.Unconfined)

    @Test
    fun writingReplacesEverythingTheDocumentHeld() = runTest {
        val file = tmp.newFile("old.ffproj").apply { writeText("a much longer earlier project file") }

        streams.openForWriting(Uri.fromFile(file).toString()).use { it.write("new".toByteArray()) }

        assertEquals("new", file.readText())
    }

    @Test
    fun readingGivesTheDocumentsBytes() = runTest {
        val file = tmp.newFile("trip.ffproj").apply { writeText("{\"format\":\"frameflow-project\"}") }

        val text = streams.openForReading(Uri.fromFile(file).toString()).use { it.readBytes().decodeToString() }

        assertEquals("{\"format\":\"frameflow-project\"}", text)
    }

    @Test
    fun aDocumentThatIsGoneCannotBeRead() = runTest {
        val missing = File(tmp.root, "missing.ffproj")

        assertFailsWith<IOException> { streams.openForReading(Uri.fromFile(missing).toString()) }
    }
}
