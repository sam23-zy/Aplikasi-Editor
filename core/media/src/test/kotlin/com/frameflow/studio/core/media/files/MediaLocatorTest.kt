package com.frameflow.studio.core.media.files

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MediaLocatorTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val dirs by lazy {
        MediaDirectories(
            projects = File(folder.root, "projects"),
            sounds = File(folder.root, "sounds"),
            fonts = File(folder.root, "fonts"),
            waveforms = File(folder.root, "waveforms"),
            analysis = File(folder.root, "analysis"),
        )
    }
    private val locator by lazy { MediaLocator(dirs) }

    @Test
    fun projectUrisPointIntoTheProjectsMediaFolder() {
        val recording = asset("ff-project:rec-a1.m4a")

        assertEquals(Uri.fromFile(File(folder.root, "projects/p1/media/rec-a1.m4a")).toString(), locator.uriOf(recording, "p1"))
        val file = locator.newProjectFile("p1", prefix = "rec", extension = "m4a", id = "b2")
        assertEquals(File(folder.root, "projects/p1/media/rec-b2.m4a"), file)
        assertTrue(locator.projectMediaDir("p1").isDirectory)
    }

    @Test
    fun soundUrisPointAtTheVersionedFile() {
        assertEquals(
            Uri.fromFile(File(folder.root, "sounds/whoosh-v${SoundFiles.VERSION}.wav")).toString(),
            locator.uriOf(asset("ff-sound:whoosh"), "p1"),
        )
        assertEquals(File(dirs.sounds, "pop-v1.wav"), SoundFiles.file(dirs.sounds, "pop"))
    }

    @Test
    fun otherUrisPassThrough() {
        listOf("content://media/external/audio/media/5", "file:///sdcard/a.mp3", "ff-project:../x", "ff-sound:Bad").forEach { uri ->
            assertEquals(uri, locator.uriOf(asset(uri), "p1"))
        }
    }

    private fun asset(uri: String) = MediaAsset("a1", uri, MediaKind.AUDIO, "a", durationUs = 1_000_000, hasAudio = true)
}
