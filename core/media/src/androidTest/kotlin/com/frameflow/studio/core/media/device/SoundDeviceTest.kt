package com.frameflow.studio.core.media.device

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.media.audio.Sound
import com.frameflow.studio.core.media.audio.SoundLibrary
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.media.probe.AndroidMediaProbe
import com.frameflow.studio.core.model.MediaKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** The built-in sounds, written as the app writes them and read back as any picked sound is. */
@RunWith(AndroidJUnit4::class)
class SoundDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dirs = DeviceMedia.directories(context)

    @Test
    fun everySoundIsWrittenAndProbes() {
        dirs.sounds.deleteRecursively()
        val library = SoundLibrary(dirs, Dispatchers.IO)
        val probe = AndroidMediaProbe(context, IdGenerator { "probed" }, Clock.System, Dispatchers.IO)

        for (sound in Sound.entries) {
            val file = runBlocking { library.ensure(sound) }
            val probed = runBlocking { probe.probe(Uri.fromFile(file).toString()) }.getOrThrow()
            assertEquals(sound.name, MediaKind.AUDIO, probed.kind)
            assertEquals(sound.name, sound.durationUs.toDouble(), probed.durationUs.toDouble(), 2_000.0)

            // The asset the editor adds names the same file, size and length.
            val asset = library.asset(sound, displayName = sound.name, nowMillis = 1)
            assertEquals(Uri.fromFile(file).toString(), MediaLocator(dirs).uriOf(asset, "any-project"))
            assertEquals(file.length(), asset.sizeBytes)
            assertEquals(sound.durationUs, asset.durationUs)
            // A second ask finds the file already made.
            val modified = file.lastModified()
            assertEquals(file, runBlocking { library.ensure(sound) })
            assertEquals(modified, file.lastModified())
        }
    }
}
