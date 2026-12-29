package com.frameflow.studio.core.media.device

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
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
 * a 640×480 one of a soft colour texture that turns and grows every frame. Both have a 1 kHz tone at
 * half scale (mono, 44.1 kHz). Also a still 320×240 video of mid grey with fixed noise, and the
 * texture as a photo.
 */
@OptIn(UnstableApi::class)
internal object TestMedia {
    const val WIDTH = 320
    const val HEIGHT = 240
    const val DURATION_US = 2_000_000L
    const val LONG_DURATION_US = 10_000_000L
    private const val FRAME_RATE = 30

    /**
     * How much longer than asked a generated video may come out: the phone's encoders can end it
     * a video or sound frame late (20 ms on Android 8, 33 ms on Android 16, none on Android 14).
     */
    private const val ENCODER_TAIL_US = 100_000L
    private const val SAMPLE_RATE = 44_100
    private const val TONE_HZ = 1_000.0

    /** The width of [linePicture]'s line, in pixels. */
    const val LINE_WIDTH = 4

    const val TEXTURE_WIDTH = 640
    const val TEXTURE_HEIGHT = 480

    /** The texture's video is kept rich, so exports at the app's bitrates have detail to spend them on. */
    private const val TEXTURE_SOURCE_BPS = 8_000_000

    /** Squares of the texture before smoothing: about the detail of a photo, far from noise. */
    private const val TEXTURE_CELL = 4

    /** How far noise moves each channel of a pixel from mid grey, at most: noise a camera might make in the dark. */
    private const val NOISE_AMPLITUDE = 24

    /** Rich enough that the source keeps its noise. */
    private const val NOISE_SOURCE_BPS = 8_000_000

    private const val STEP_US = 500_000L
    private val STEPS = listOf(Color.RED to 440.0, Color.GREEN to 550.0, Color.BLUE to 660.0, Color.WHITE to 880.0)
    private const val REMUX_BUFFER_BYTES = 4 * 1024 * 1024

    @Volatile
    private var twoColours: MediaAsset? = null

    @Volatile
    private var texture: MediaAsset? = null

    @Volatile
    private var longTexture: MediaAsset? = null

    @Volatile
    private var noise: MediaAsset? = null

    @Volatile
    private var steps: MediaAsset? = null

    private val solids = mutableMapOf<String, MediaAsset>()
    private val tones = mutableMapOf<String, MediaAsset>()

    fun twoColourVideo(context: Context): MediaAsset = twoColours ?: synchronized(this) {
        twoColours ?: make(context, "two-colours", WIDTH, HEIGHT, ::writePicture, emptyList(), sourceBps = null).also { twoColours = it }
    }

    /**
     * Busy enough that every frame costs bits and soft enough that an encoder can meet the app's
     * bitrates: random noise cannot be squeezed to them by a software encoder at its coarsest step.
     */
    fun textureVideo(context: Context): MediaAsset = texture ?: synchronized(this) {
        texture ?: make(context, "texture", TEXTURE_WIDTH, TEXTURE_HEIGHT, ::writeTexture, listOf(turning()), TEXTURE_SOURCE_BPS)
            .also { texture = it }
    }

    /** As [textureVideo], lasting 10 s: long enough for a filmstrip of twenty frames. */
    fun longTextureVideo(context: Context): MediaAsset = longTexture ?: synchronized(this) {
        longTexture ?: make(
            context,
            "texture-long",
            TEXTURE_WIDTH,
            TEXTURE_HEIGHT,
            ::writeTexture,
            listOf(turning()),
            TEXTURE_SOURCE_BPS,
            durationUs = LONG_DURATION_US,
        ).also { longTexture = it }
    }

    /** A 320×240, 30 fps, 2 s video whose left half is [leftArgb] and right half [rightArgb], with the usual tone. */
    fun splitVideo(context: Context, leftArgb: Int, rightArgb: Int): MediaAsset = synchronized(this) {
        val name = "split-%08x-%08x".format(leftArgb, rightArgb)
        solids.getOrPut(name) { make(context, name, WIDTH, HEIGHT, { writePicture(it, leftArgb, rightArgb) }, emptyList(), sourceBps = null) }
    }

    /**
     * Red, green, blue and white for 0.5 s each (2 s), with tones of 440, 550, 660 and 880 Hz: a
     * 320×240, 30 fps video whose every half second looks and sounds different.
     */
    fun stepsVideo(context: Context): MediaAsset = steps ?: synchronized(this) {
        steps ?: makeSteps(context).also { steps = it }
    }

    /** [asset]'s samples, as they are, in a file that says to show them turned 90° clockwise. */
    fun sideways(context: Context, asset: MediaAsset): MediaAsset = remux(context, asset, "sideways", orientationDegrees = 90, keepSound = true)

    /** [asset]'s video track alone, without its sound. */
    fun silent(context: Context, asset: MediaAsset): MediaAsset = remux(context, asset, "silent", orientationDegrees = 0, keepSound = false)

    /** A still 320×240 picture of mid grey whose pixels are each moved by noise, the same in every frame. */
    fun noiseVideo(context: Context): MediaAsset = noise ?: synchronized(this) {
        noise ?: make(context, "noise", WIDTH, HEIGHT, ::writeNoise, emptyList(), NOISE_SOURCE_BPS).also { noise = it }
    }

    /** The texture as a photo, standing still: a picture with detail everywhere. */
    fun texturePicture(context: Context): MediaAsset {
        val file = File(context.cacheDir, "device-test-texture.png").also(::writeTexture)
        return MediaAsset(
            id = "texture-picture",
            uri = Uri.fromFile(file).toString(),
            kind = MediaKind.IMAGE,
            displayName = file.name,
            mimeType = MimeTypes.IMAGE_PNG,
            width = TEXTURE_WIDTH,
            height = TEXTURE_HEIGHT,
        )
    }

    /** A 320×240, 30 fps video of one colour, [argb], lasting [durationUs] (2 s), with a half-scale tone at [toneHz]. */
    fun solidVideo(context: Context, argb: Int, name: String, toneHz: Double = TONE_HZ, durationUs: Long = DURATION_US): MediaAsset =
        synchronized(this) {
            solids.getOrPut("$name-$toneHz-$durationUs") {
                val file = "solid-$name-${toneHz.roundToInt()}-${durationUs / 1_000}"
                make(context, file, WIDTH, HEIGHT, { writeSolid(it, argb) }, emptyList(), sourceBps = null, toneHz, durationUs)
            }
        }

    /** A sound file alone: a tone at [hz] for [seconds], at [amplitude] of full scale, read by the app's probe. */
    fun toneAudio(context: Context, hz: Double, seconds: Double, amplitude: Double): MediaAsset = synchronized(this) {
        val name = "tone-${hz.roundToInt()}-${(seconds * 1_000).roundToInt()}-${(amplitude * 100).roundToInt()}"
        tones.getOrPut(name) {
            val file = File(context.cacheDir, "device-test-$name.wav")
            writeTone(file, hz, seconds, amplitude)
            val probe = AndroidMediaProbe(context, IdGenerator { name }, Clock.System, Dispatchers.IO)
            val asset = runBlocking { probe.probe(Uri.fromFile(file).toString()) }.getOrThrow()
            check(asset.kind == MediaKind.AUDIO && asset.durationUs > 0) { "The test sound came out wrong: $asset" }
            asset
        }
    }

    /** A red picture the size of the test videos with a green upright line, [LINE_WIDTH] px wide, centred at a tenth of its width. */
    fun linePicture(context: Context): MediaAsset {
        val file = File(context.cacheDir, "device-test-line.png")
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.RED)
        val canvas = Canvas(bitmap)
        val centre = WIDTH / 10f
        canvas.drawRect(centre - LINE_WIDTH / 2f, 0f, centre + LINE_WIDTH / 2f, HEIGHT.toFloat(), Paint().apply { color = Color.GREEN })
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return MediaAsset(
            id = "line-picture",
            uri = Uri.fromFile(file).toString(),
            kind = MediaKind.IMAGE,
            displayName = file.name,
            mimeType = MimeTypes.IMAGE_PNG,
            width = WIDTH,
            height = HEIGHT,
        )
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

    /**
     * The four steps one after another, their samples copied as they are, so that each step starts
     * with a key frame, at 0, 0.5, 1 and 1.5 s, on every level. Through an encoder, the key frames
     * would be where that encoder puts them (only at the start on Android 8's emulator), and a step
     * could last a frame longer (Android 16).
     */
    private fun makeSteps(context: Context): MediaAsset {
        val parts = STEPS.map { (argb, hz) -> solidVideo(context, argb, "step-%08x".format(argb), toneHz = hz, durationUs = STEP_US) }
        val dir = File(context.cacheDir, "device-test-steps").apply {
            deleteRecursively()
            mkdirs()
        }
        val video = File(dir, "steps.mp4")
        val muxer = MediaMuxer(video.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            var tracks: Map<String, Int>? = null
            val buffer = ByteBuffer.allocate(REMUX_BUFFER_BYTES)
            val info = MediaCodec.BufferInfo()
            parts.forEachIndexed { index, part ->
                val extractor = MediaExtractor()
                try {
                    extractor.setDataSource(checkNotNull(Uri.parse(part.uri).path))
                    val kinds = (0 until extractor.trackCount).associateBy { kindOf(extractor.getTrackFormat(it)) }
                    val muxed = tracks ?: kinds.mapValues { (_, track) -> muxer.addTrack(extractor.getTrackFormat(track)) }.also {
                        tracks = it
                        muxer.start()
                    }
                    kinds.values.forEach(extractor::selectTrack)
                    while (true) {
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0) break
                        // A sample of the encoder's tail, past the step's length, would land on the next step.
                        if (extractor.sampleTime in 0 until STEP_US) {
                            val key = extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0
                            info.set(0, size, index * STEP_US + extractor.sampleTime, if (key) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                            muxer.writeSampleData(muxed.getValue(kindOf(extractor.getTrackFormat(extractor.sampleTrackIndex))), buffer, info)
                        }
                        extractor.advance()
                    }
                } finally {
                    extractor.release()
                }
            }
            muxer.stop()
        } finally {
            muxer.release()
        }
        val asset = probe(context, "steps", video)
        check(asset.width == WIDTH && asset.height == HEIGHT && asset.hasAudio && asset.durationUs > 0) { "The steps video came out wrong: $asset" }
        return asset
    }

    private fun kindOf(format: MediaFormat): String = format.getString(MediaFormat.KEY_MIME).orEmpty().substringBefore('/')

    private fun remux(context: Context, asset: MediaAsset, name: String, orientationDegrees: Int, keepSound: Boolean): MediaAsset = synchronized(this) {
        val output = File(context.cacheDir, "device-test-$name-${asset.id}.mp4").apply { delete() }
        val extractor = MediaExtractor()
        val muxer = MediaMuxer(output.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            extractor.setDataSource(checkNotNull(Uri.parse(asset.uri).path))
            val tracks = mutableMapOf<Int, Int>()
            for (index in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(index)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/") || keepSound && mime.startsWith("audio/")) {
                    tracks[index] = muxer.addTrack(format)
                    extractor.selectTrack(index)
                }
            }
            muxer.setOrientationHint(orientationDegrees)
            muxer.start()
            val buffer = ByteBuffer.allocate(REMUX_BUFFER_BYTES)
            val info = MediaCodec.BufferInfo()
            while (true) {
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                val key = extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0
                info.set(0, size, extractor.sampleTime, if (key) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                muxer.writeSampleData(tracks.getValue(extractor.sampleTrackIndex), buffer, info)
                extractor.advance()
            }
            muxer.stop()
        } finally {
            muxer.release()
            extractor.release()
        }
        probe(context, "$name-${asset.id}", output)
    }

    private fun probe(context: Context, id: String, file: File): MediaAsset {
        val probe = AndroidMediaProbe(context, IdGenerator { id }, Clock.System, Dispatchers.IO)
        return runBlocking { probe.probe(Uri.fromFile(file).toString()) }.getOrThrow()
    }

    private fun make(
        context: Context,
        name: String,
        width: Int,
        height: Int,
        draw: (File) -> Unit,
        effects: List<Effect>,
        sourceBps: Int?,
        toneHz: Double = TONE_HZ,
        durationUs: Long = DURATION_US,
    ): MediaAsset {
        val dir = File(context.cacheDir, "device-test-$name").apply {
            deleteRecursively()
            mkdirs()
        }
        val picture = File(dir, "$name.png").also(draw)
        val tone = File(dir, "tone.wav").also { writeTone(it, toneHz, seconds = durationUs / 1_000_000.0) }
        val video = File(dir, "$name.mp4")

        val image = EditedMediaItem.Builder(
            MediaItem.Builder()
                .setUri(Uri.fromFile(picture))
                .setMimeType(MimeTypes.IMAGE_PNG)
                .setImageDurationMs(durationUs / 1_000)
                .build(),
        ).setFrameRate(FRAME_RATE).setEffects(Effects(emptyList(), effects)).build()
        val sound = EditedMediaItem.Builder(
            MediaItem.Builder().setUri(Uri.fromFile(tone)).setMimeType(MimeTypes.AUDIO_WAV).build(),
        ).build()
        val composition = Composition.Builder(
            EditedMediaItemSequence.withVideoFrom(listOf(image)),
            EditedMediaItemSequence.withAudioFrom(listOf(sound)),
        ).build()
        DeviceMedia.render(context, composition, video, sourceBps)

        val probe = AndroidMediaProbe(context, IdGenerator { name }, Clock.System, Dispatchers.IO)
        val asset = runBlocking { probe.probe(Uri.fromFile(video).toString()) }.getOrThrow()
        check(asset.width == width && asset.height == height && asset.hasAudio && asset.durationUs - durationUs in 0..ENCODER_TAIL_US) {
            "The test video came out wrong: $asset"
        }
        // Tests time their projects from the length asked for, which the file holds in full.
        return asset.copy(durationUs = durationUs)
    }

    private fun writeSolid(file: File, argb: Int) {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(argb)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    private fun writePicture(file: File, leftArgb: Int = Color.RED, rightArgb: Int = Color.BLUE) {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint()
        paint.color = leftArgb
        canvas.drawRect(0f, 0f, WIDTH / 2f, HEIGHT.toFloat(), paint)
        paint.color = rightArgb
        canvas.drawRect(WIDTH / 2f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), paint)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    /** Random colours in [TEXTURE_CELL]-pixel squares, smoothed into one another. */
    private fun writeTexture(file: File) {
        val random = Random(7)
        val columns = TEXTURE_WIDTH / TEXTURE_CELL
        val rows = TEXTURE_HEIGHT / TEXTURE_CELL
        val pixels = IntArray(columns * rows) { Color.rgb(random.nextInt(256), random.nextInt(256), random.nextInt(256)) }
        val squares = Bitmap.createBitmap(pixels, columns, rows, Bitmap.Config.ARGB_8888)
        val bitmap = Bitmap.createScaledBitmap(squares, TEXTURE_WIDTH, TEXTURE_HEIGHT, true)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        squares.recycle()
        bitmap.recycle()
    }

    private fun writeNoise(file: File) {
        val random = Random(11)
        fun channel() = 128 + random.nextInt(-NOISE_AMPLITUDE, NOISE_AMPLITUDE + 1)
        val pixels = IntArray(WIDTH * HEIGHT) { Color.rgb(channel(), channel(), channel()) }
        val bitmap = Bitmap.createBitmap(pixels, WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    /** A tone as a 16-bit mono WAV file: by default 2 s at 1 kHz and half scale. */
    fun writeTone(file: File, hz: Double = TONE_HZ, seconds: Double = DURATION_US / 1_000_000.0, amplitude: Double = 0.5) {
        val samples = (SAMPLE_RATE * seconds).roundToInt()
        val pcm = ByteBuffer.allocate(samples * 2).order(ByteOrder.LITTLE_ENDIAN)
        repeat(samples) { i ->
            pcm.putShort((amplitude * Short.MAX_VALUE * sin(2 * PI * hz * i / SAMPLE_RATE)).roundToInt().toShort())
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
