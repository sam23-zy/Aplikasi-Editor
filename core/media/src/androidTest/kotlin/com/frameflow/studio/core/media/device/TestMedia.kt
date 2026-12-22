package com.frameflow.studio.core.media.device

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.media.probe.AndroidMediaProbe
import com.frameflow.studio.core.model.MediaAsset
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/**
 * Real media made on the device for the tests: a 320×240, 30 fps, 2 s video whose left half is
 * red and right half is blue, with a 1 kHz tone at half scale (mono, 44.1 kHz). Made once per
 * run with Transformer and read back by the app's own probe.
 */
@OptIn(UnstableApi::class)
internal object TestMedia {
    const val WIDTH = 320
    const val HEIGHT = 240
    const val DURATION_US = 2_000_000L
    private const val FRAME_RATE = 30
    private const val SAMPLE_RATE = 44_100
    private const val TONE_HZ = 1_000.0

    @Volatile
    private var twoColours: MediaAsset? = null

    fun twoColourVideo(context: Context): MediaAsset =
        twoColours ?: synchronized(this) { twoColours ?: make(context).also { twoColours = it } }

    private fun make(context: Context): MediaAsset {
        val dir = File(context.cacheDir, "device-test-media").apply {
            deleteRecursively()
            mkdirs()
        }
        val picture = File(dir, "two-colours.png").also(::writePicture)
        val tone = File(dir, "tone.wav").also(::writeTone)
        val video = File(dir, "two-colours.mp4")

        val image = EditedMediaItem.Builder(
            MediaItem.Builder()
                .setUri(Uri.fromFile(picture))
                .setMimeType(MimeTypes.IMAGE_PNG)
                .setImageDurationMs(DURATION_US / 1_000)
                .build(),
        ).setFrameRate(FRAME_RATE).build()
        val sound = EditedMediaItem.Builder(
            MediaItem.Builder().setUri(Uri.fromFile(tone)).setMimeType(MimeTypes.AUDIO_WAV).build(),
        ).build()
        val composition = Composition.Builder(
            EditedMediaItemSequence.withVideoFrom(listOf(image)),
            EditedMediaItemSequence.withAudioFrom(listOf(sound)),
        ).build()
        DeviceMedia.render(context, composition, video)

        val probe = AndroidMediaProbe(context, IdGenerator { "two-colours" }, Clock.System, Dispatchers.IO)
        val asset = runBlocking { probe.probe(Uri.fromFile(video).toString()) }.getOrThrow()
        check(asset.width == WIDTH && asset.height == HEIGHT && asset.hasAudio && asset.durationUs > 0) {
            "The test video came out wrong: $asset"
        }
        return asset
    }

    private fun writePicture(file: File) {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint()
        paint.color = Color.RED
        canvas.drawRect(0f, 0f, WIDTH / 2f, HEIGHT.toFloat(), paint)
        paint.color = Color.BLUE
        canvas.drawRect(WIDTH / 2f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), paint)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    /** 16-bit mono PCM in a WAV container. */
    private fun writeTone(file: File) {
        val samples = (SAMPLE_RATE * DURATION_US / 1_000_000).toInt()
        val pcm = ByteBuffer.allocate(samples * 2).order(ByteOrder.LITTLE_ENDIAN)
        repeat(samples) { i ->
            pcm.putShort((0.5 * Short.MAX_VALUE * sin(2 * PI * TONE_HZ * i / SAMPLE_RATE)).roundToInt().toShort())
        }
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + samples * 2); put("WAVE".toByteArray())
            put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(1)
            putInt(SAMPLE_RATE); putInt(SAMPLE_RATE * 2); putShort(2); putShort(16)
            put("data".toByteArray()); putInt(samples * 2)
        }
        DataOutputStream(file.outputStream()).use {
            it.write(header.array())
            it.write(pcm.array())
        }
    }
}
