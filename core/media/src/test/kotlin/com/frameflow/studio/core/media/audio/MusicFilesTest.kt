package com.frameflow.studio.core.media.audio

import com.frameflow.studio.core.autoedit.music.MusicTrack
import java.io.File
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The files of rendered music: whole or not there, and only the current version kept. */
class MusicFilesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val track = MusicTrack.OPEN_ROAD
    private val dir get() = folder.root

    @Test
    fun aTrackIsKeptUnderItsIdAndVersion() {
        assertEquals(File(dir, "open-road-v${track.version}.m4a"), MusicFiles.file(dir, track))
    }

    @Test
    fun leftoverPartFileIsReplaced() {
        // The process died while this was written.
        val leftover = File(dir, MusicFiles.file(dir, track).name + ".part").apply { writeText("cut short") }

        val file = MusicFiles.write(dir, track) { part -> part.appendText("whole") }

        assertEquals(MusicFiles.file(dir, track), file)
        assertEquals("whole", file.readText(), "rendered afresh, not added to the leftover")
        assertFalse(leftover.exists())
        assertEquals(listOf(file.name), dir.list()!!.toList())
    }

    @Test
    fun aRenderCutShortLeavesNothing() {
        assertFailsWith<IOException> {
            MusicFiles.write(dir, track) { part ->
                part.writeText("half")
                throw IOException("The encoder stopped")
            }
        }
        assertEquals(emptyList(), dir.list()!!.toList())

        assertFailsWith<IOException>("a render that wrote nothing is no file") { MusicFiles.write(dir, track) {} }
        assertEquals(emptyList(), dir.list()!!.toList())
    }

    @Test
    fun olderVersionsAreDeleted() {
        val older = File(dir, "open-road-v0.m4a").apply { writeText("old") }
        val olderPart = File(dir, "open-road-v0.m4a.part").apply { writeText("old") }
        val newer = File(dir, "open-road-v${track.version + 1}.m4a").apply { writeText("from a later version") }
        val current = MusicFiles.file(dir, track).apply { writeText("current") }
        val others = listOf(
            File(dir, "neon-rush-v1.m4a"),
            File(dir, "neon-rush-v1.m4a.part"),
            File(dir, "open-road-vibe-v1.m4a"),
            File(dir, "notes.txt"),
        ).onEach { it.writeText("not this track") }

        MusicFiles.prepare(dir, track)

        assertFalse(older.exists())
        assertFalse(olderPart.exists())
        assertFalse(newer.exists())
        assertEquals("current", current.readText())
        assertTrue(others.all { it.exists() }, "other tracks, and files of other names, are left alone")
    }
}
