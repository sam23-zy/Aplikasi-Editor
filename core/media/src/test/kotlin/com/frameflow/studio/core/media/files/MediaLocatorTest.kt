package com.frameflow.studio.core.media.files

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.media.audio.MusicFiles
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
            music = File(folder.root, "music"),
            art = File(folder.root, "assets"),
            templates = File(folder.root, "templates"),
            placeholders = File(folder.root, "placeholders"),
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
    fun musicResolvesToItsFile() {
        val track = MusicTrack.OPEN_ROAD

        assertEquals(
            Uri.fromFile(File(folder.root, "music/open-road-v${track.version}.m4a")).toString(),
            locator.uriOf(asset("ff-music:open-road"), "p1"),
        )
        assertEquals(File(dirs.music, "open-road-v${track.version}.m4a"), MusicFiles.file(dirs.music, track))
    }

    @Test
    fun artUrisPointAtTheirFiles() {
        assertEquals(
            Uri.fromFile(File(folder.root, "assets/sticker-heart-v1.png")).toString(),
            locator.uriOf(asset("ff-sticker:heart"), "p1"),
        )
        assertEquals(
            Uri.fromFile(File(folder.root, "assets/bg-snow-1080x1920-v1.png")).toString(),
            locator.uriOf("ff-bg:snow-1080x1920", "p1"),
        )
        assertEquals("a broken name is passed through", "ff-bg:snow", locator.uriOf("ff-bg:snow", "p1"))
    }

    @Test
    fun otherUrisPassThrough() {
        listOf(
            "content://media/external/audio/media/5",
            "file:///sdcard/a.mp3",
            "ff-project:../x",
            "ff-sound:Bad",
            "ff-music:../x",
            "ff-music:no-such-track",
        ).forEach { uri ->
            assertEquals(uri, locator.uriOf(asset(uri), "p1"))
        }
    }

    private fun asset(uri: String) = MediaAsset("a1", uri, MediaKind.AUDIO, "a", durationUs = 1_000_000, hasAudio = true)
}
