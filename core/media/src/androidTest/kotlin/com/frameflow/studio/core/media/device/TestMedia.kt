package com.frameflow.studio.core.media.device

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Effect
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.MatrixTransformation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.media.probe.AndroidMediaProbe
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/**
 * Real media made on the device for the tests, once per run with Transformer and read back by the
 * app's own probe: a 320×240, 30 fps, 2 s video whose left half is red and right half is blue, and
 * a 640×480 one of noise that turns and grows every frame. Both have a 1 kHz tone at half scale
 * (mono, 44.1 kHz).
 */
@OptIn(UnstableApi::class)
internal object TestMedia {
    const val WIDTH = 320
    const val HEIGHT = 240
    const val DURATION_US = 2_000_000L
    private const val FRAME_RATE = 30
    private const val SAMPLE_RATE = 44_100
    private const val TONE_HZ = 1_000.0

    const val NOISE_WIDTH = 640
    const val NOISE_HEIGHT = 480

    @Volatile
    private var twoColours: MediaAsset? = null

    @Volatile
    private var noise: MediaAsset? = null

    fun twoColourVideo(context: Context): MediaAsset = twoColours ?: synchronized(this) {
        twoColours ?: make(context, "two-colours", WIDTH, HEIGHT, ::writePicture, emptyList()).also { twoColours = it }
    }

    /** Hard to compress, so an encoder spends all the bitrate it is given on it. */
    fun noiseVideo(context: Context): MediaAsset = noise ?: synchronized(this) {
        noise ?: make(context, "noise", NOISE_WIDTH, NOISE_HEIGHT, ::writeNoise, listOf(turning())).also { noise = it }
    }

    /** The two-colour picture itself, as a photo for a photo clip. */
    fun twoColourPicture(context: Context): MediaAsset {
        val file = File(context.cacheDir, "device-test-picture.png").also(::writePicture)
        return MediaAsset(
            id = "picture",
            uri = Uri.fromFile(file).toString(),
            kind = MediaKind.IMAGE,
            displayName = file.name,
            mimeType = MimeTypes.IMAGE_PNG,
            width = WIDTH,
            height = HEIGHT,
        )
    }

    /** Turns the picture 40° and grows it a fifth every second, so no two frames are alike. */
    private fun turning() = MatrixTransformation { timeUs ->
        val seconds = timeUs / 1_000_000f
        Matrix().apply {
            postScale(1.3f + 0.2f * seconds, 1.3f + 0.2f * seconds)
            postRotate(40f * seconds)
        }
    }

    private fun make(context: Context, name: String, width: Int, height: Int, draw: (File) -> Unit, effects: List<Effect>): MediaAsset {
        val dir = File(context.cacheDir, "device-test-$name").apply {
            deleteRecursively()
            mkdirs()
        }
        val picture = File(dir, "$name.png").also(draw)
        val tone = File(dir, "tone.wav").also(::writeTone)
        val video = File(dir, "$name.mp4")

        val image = EditedMediaItem.Builder(
            MediaItem.Builder()
                .setUri(Uri.fromFile(picture))
                .setMimeType(MimeTypes.IMAGE_PNG)
                .setImageDurationMs(DURATION_US / 1_000)
                .build(),
        ).setFrameRate(FRAME_RATE).setEffects(Effects(emptyList(), effects)).build()
        val sound = EditedMediaItem.Builder(
            MediaItem.Builder().setUri(Uri.fromFile(tone)).setMimeType(MimeTypes.AUDIO_WAV).build(),
        ).build()
        val composition = Composition.Builder(
            EditedMediaItemSequence.withVideoFrom(listOf(image)),
            EditedMediaItemSequence.withAudioFrom(listOf(sound)),
        ).build()
        DeviceMedia.render(context, composition, video)

        val probe = AndroidMediaProbe(context, IdGenerator { name }, Clock.System, Dispatchers.IO)
        val asset = runBlocking { probe.probe(Uri.fromFile(video).toString()) }.getOrThrow()
        check(asset.width == width && asset.height == height && asset.hasAudio && asset.durationUs > 0) {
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

    private fun writeNoise(file: File) {
        val random = Random(7)
        val pixels = IntArray(NOISE_WIDTH * NOISE_HEIGHT) { Color.rgb(random.nextInt(256), random.nextInt(256), random.nextInt(256)) }
        val bitmap = Bitmap.createBitmap(pixels, NOISE_WIDTH, NOISE_HEIGHT, Bitmap.Config.ARGB_8888)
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
