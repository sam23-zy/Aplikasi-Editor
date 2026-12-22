package com.frameflow.studio.core.media.device

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.media.probe.AndroidMediaProbe
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The probe reads sound files from the phone's own decoders, and refuses what is not sound. */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class ProbeDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val probe = AndroidMediaProbe(context, IdGenerator { "sound" }, Clock.System, Dispatchers.IO)

    @Test
    fun probe_readsAWavAsAudio() {
        val wav = File(context.cacheDir, "probe-tone.wav").also(TestMedia::writeTone)

        val asset = probed(wav).getOrThrow()

        assertSound(asset, toleranceUs = 20_000)
    }

    @Test
    fun probe_readsAnM4aAsAudio() {
        val wav = File(context.cacheDir, "probe-tone.wav").also(TestMedia::writeTone)
        val m4a = File(context.cacheDir, "probe-tone.m4a")
        val sound = EditedMediaItem.Builder(MediaItem.Builder().setUri(Uri.fromFile(wav)).setMimeType(MimeTypes.AUDIO_WAV).build()).build()
        DeviceMedia.render(context, Composition.Builder(EditedMediaItemSequence.withAudioFrom(listOf(sound))).build(), m4a)

        val asset = probed(m4a).getOrThrow()

        // AAC adds a few milliseconds of priming at the start.
        assertSound(asset, toleranceUs = 60_000)
    }

    @Test
    fun probe_refusesATextFileNamedMp3() {
        val fake = File(context.cacheDir, "probe-fake.mp3").apply { writeText("not a song at all") }

        assertTrue(probed(fake).isFailure)
    }

    private fun probed(file: File): Result<MediaAsset> = runBlocking { probe.probe(Uri.fromFile(file).toString()) }

    private fun assertSound(asset: MediaAsset, toleranceUs: Long) {
        assertEquals(MediaKind.AUDIO, asset.kind)
        assertTrue(asset.hasAudio)
        assertEquals(0 to 0, asset.width to asset.height)
        assertEquals(TestMedia.DURATION_US.toDouble(), asset.durationUs.toDouble(), toleranceUs.toDouble())
    }
}
