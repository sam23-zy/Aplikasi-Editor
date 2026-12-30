package com.frameflow.studio.core.ai.autoedit

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.media.files.cacheFolder
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AutoEditCacheTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val root = File(context.cacheFolder(), "auto-edit")
    private val hour = 60L * 60 * 1_000
    private var now = 1_800_000_000_000L
    private val cache = AutoEditCache(context, Clock { now })

    @After
    fun clear() {
        root.deleteRecursively()
    }

    @Test
    fun answersAreSavedAndReadBack() {
        val text = "{\"summary\": \"Sunset, then the beach\"}\nSelamat — ✓"

        val name = cache.saveAnswer(text)

        assertEquals(text, cache.readAnswer(name))
        assertTrue(File(root, "answers/$name").isFile)
        assertNotEquals(name, cache.saveAnswer(text))
        cache.deleteAnswer(name)
        assertNull(cache.readAnswer(name))
    }

    @Test
    fun eachRunHasItsOwnFolderUntilItIsDeleted() {
        val first = cache.newRun()
        val second = cache.newRun()
        File(first, "c1-photo.jpg").writeText("picture")

        assertNotEquals(first, second)
        assertEquals(File(root, "inputs"), first.parentFile)
        assertTrue(second.isDirectory)
        cache.deleteRun(first)
        assertFalse(first.exists())
        assertTrue(second.isDirectory)
    }

    @Test
    fun sweepEmptiesInputsAndKeepsAnswersForADay() {
        now -= 25 * hour
        val old = cache.saveAnswer("old")
        now += 2 * hour
        val recent = cache.saveAnswer("recent")
        cache.newRun().resolve("c1.aac").writeText("sound")
        cache.newRun().resolve("c2-500000.jpg").writeText("picture")
        File(root, "answers/answer-1.txt.part").writeText("cut short")
        now += 23 * hour

        // The next start of the app sweeps what the last one left.
        val next = AutoEditCache(context, Clock { now })
        next.sweep()

        assertNull(next.readAnswer(old))
        assertEquals("recent", next.readAnswer(recent))
        assertEquals(listOf(recent), File(root, "answers").list()!!.toList())
        assertEquals(0, File(root, "inputs").list()!!.size)
    }

    @Test
    fun aRunStillGoingIsNotSwept() {
        val running = cache.newRun()
        File(running, "c1-500000.jpg").writeText("picture")

        cache.sweep()

        assertTrue(File(running, "c1-500000.jpg").isFile)
        cache.deleteRun(running)
        assertFalse(running.exists())
    }

    @Test
    fun namesThatAreNotItsOwnAreRefused() {
        val outside = File(root, "projects/x").apply {
            parentFile!!.mkdirs()
            writeText("a project")
        }
        cache.saveAnswer("mine")
        File(root, "answers/notes.txt").writeText("not an answer")

        assertNull(cache.readAnswer("../projects/x"))
        cache.deleteAnswer("../projects/x")
        assertTrue(outside.isFile)
        assertNull(cache.readAnswer("notes.txt"))
        assertNull(cache.readAnswer(outside.path))
        cache.deleteRun(File(root, "projects"))
        cache.deleteRun(File(root, "inputs/../projects"))
        assertTrue(outside.isFile)
    }
}
