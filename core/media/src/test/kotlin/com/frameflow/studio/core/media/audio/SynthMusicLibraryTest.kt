package com.frameflow.studio.core.media.audio

import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.media.files.MediaDirectories
import java.io.File
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SynthMusicLibraryTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun whetherATrackIsMadeIsLookedUpOffTheCallersThread() = runTest {
        val io = CountingDispatcher(StandardTestDispatcher(testScheduler))
        val root = folder.root
        val dirs = MediaDirectories(
            File(root, "projects"), File(root, "sounds"), File(root, "fonts"), File(root, "waveforms"), File(root, "analysis"),
            File(root, "music"), File(root, "assets"), File(root, "templates"), File(root, "placeholders"),
        )

        val ready = SynthMusicLibrary(dirs, io).isReady(MusicTrack.entries.first())

        assertFalse(ready)
        assertTrue("The disk was read on the caller's thread", io.dispatches > 0)
    }

    /** Runs its work on [inner], counting how often it is handed some. */
    private class CountingDispatcher(private val inner: CoroutineDispatcher) : CoroutineDispatcher() {
        var dispatches = 0

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            dispatches++
            inner.dispatch(context, block)
        }
    }
}
