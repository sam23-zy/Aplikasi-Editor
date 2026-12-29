package com.frameflow.studio.core.media.probe

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.media.store.DeviceMedia
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowMediaExtractor
import org.robolectric.shadows.ShadowMediaMetadataRetriever
import org.robolectric.shadows.util.DataSource

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AndroidMediaProbeTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()
    // Robolectric lists no codecs: the probes here play every sound unless a test says otherwise.
    private val probe = probe(AudioDecoders { true })
    private val videoUri = Uri.parse("content://media/external/video/media/7")

    @Test
    fun portraitPhoneVideoKeepsItsStoredSizeAndTheFilesRotation() = runTest {
        registerVideo(videoUri, width = 1920, height = 1080, rotation = 90, durationMs = 12_345)
        // Before Android 10 the gallery has no rotation for videos: the file is the authority.
        val hint = deviceMedia(kind = MediaKind.VIDEO, orientation = 0, durationMs = 12_000)

        val asset = probe.probe(videoUri.toString(), hint).getOrThrow()

        assertEquals(
            MediaAsset(
                id = "asset-1",
                uri = videoUri.toString(),
                kind = MediaKind.VIDEO,
                displayName = "clip.mp4",
                mimeType = "video/mp4",
                durationUs = 12_345_000,
                width = 1920,
                height = 1080,
                rotationDegrees = 90,
                frameRate = 30f,
                hasAudio = true,
                sizeBytes = 4_096,
                dateTakenMillis = 1_700_000_000_000,
                importedAtMillis = 99,
            ),
            asset,
        )
        assertEquals(1080, asset.displayWidth)
        assertEquals(1920, asset.displayHeight)
    }

    @Test
    fun videoWithoutAHintIsRecognisedFromTheFileItself() = runTest {
        registerVideo(videoUri, width = 1280, height = 720, rotation = 0, durationMs = 2_000, withAudio = false)

        val asset = probe.probe(videoUri.toString(), hint = null).getOrThrow()

        assertEquals(MediaKind.VIDEO, asset.kind)
        assertEquals(2_000_000L, asset.durationUs)
        assertEquals("7", asset.displayName)
        assertEquals(false, asset.hasAudio)
    }

    @Test
    fun videoThatCannotBeReadFailsTheProbe() = runTest {
        ShadowMediaMetadataRetriever.addException(
            DataSource.toDataSource(context, videoUri),
            IllegalArgumentException("permission revoked"),
        )

        assertTrue(probe.probe(videoUri.toString(), deviceMedia(kind = MediaKind.VIDEO)).isFailure)
    }

    @Test
    fun photoReadsItsSizeAndExifRotation() = runTest {
        val file = jpeg(width = 40, height = 20, exifOrientation = ExifInterface.ORIENTATION_ROTATE_90)

        val asset = probe.probe(Uri.fromFile(file).toString(), hint = null).getOrThrow()

        assertEquals(MediaKind.IMAGE, asset.kind)
        assertEquals(40, asset.width)
        assertEquals(20, asset.height)
        assertEquals(90, asset.rotationDegrees)
        assertEquals("image/jpeg", asset.mimeType)
        assertEquals(file.name, asset.displayName)
        assertEquals(file.length(), asset.sizeBytes)
        assertEquals(0L, asset.durationUs)
    }

    @Test
    fun photoThatIsNotAnImageFailsTheProbe() = runTest {
        val file = folder.newFile("broken.jpg").apply { writeText("not an image") }

        assertTrue(probe.probe(Uri.fromFile(file).toString(), deviceMedia(kind = MediaKind.IMAGE)).isFailure)
    }

    @Test
    fun soundFileIsReadAsAudio() = runTest {
        val uri = Uri.parse("content://media/external/audio/media/9")
        val source = DataSource.toDataSource(context, uri)
        ShadowMediaMetadataRetriever.addMetadata(source, MediaMetadataRetriever.METADATA_KEY_DURATION, "2000")
        ShadowMediaMetadataRetriever.addMetadata(source, MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO, "yes")
        ShadowMediaMetadataRetriever.addMetadata(source, MediaMetadataRetriever.METADATA_KEY_MIMETYPE, "audio/mp4")
        ShadowMediaExtractor.addTrack(source, MediaFormat.createAudioFormat("audio/mp4a-latm", 44_100, 1), ByteArray(0))

        val asset = probe.probe(uri.toString(), hint = null).getOrThrow()

        assertEquals(MediaKind.AUDIO, asset.kind)
        assertEquals(2_000_000L, asset.durationUs)
        assertEquals(true, asset.hasAudio)
        assertEquals(0 to 0, asset.width to asset.height)
        assertEquals("audio/mp4", asset.mimeType)
    }

    @Test
    fun soundLengthComesFromTheTrackWhenTheFileDoesNotSay() = runTest {
        val uri = Uri.parse("content://media/external/audio/media/10")
        val source = DataSource.toDataSource(context, uri)
        ShadowMediaMetadataRetriever.addMetadata(source, MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO, "yes")
        val format = MediaFormat.createAudioFormat("audio/raw", 44_100, 1).apply { setLong(MediaFormat.KEY_DURATION, 1_500_000) }
        ShadowMediaExtractor.addTrack(source, format, ByteArray(0))

        assertEquals(1_500_000L, probe.probe(uri.toString(), hint = null).getOrThrow().durationUs)
    }

    @Test
    fun soundWithNoDecodableTrackIsRefusedNamingItsFormat() = runTest {
        val uri = Uri.parse("content://media/external/audio/media/11")
        val source = DataSource.toDataSource(context, uri)
        ShadowMediaMetadataRetriever.addMetadata(source, MediaMetadataRetriever.METADATA_KEY_DURATION, "2000")
        ShadowMediaMetadataRetriever.addMetadata(source, MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO, "yes")
        ShadowMediaExtractor.addTrack(source, MediaFormat.createAudioFormat("audio/vnd.dts", 48_000, 6), ByteArray(0))

        val failure = probe(AudioDecoders { false }).probe(uri.toString(), hint = null).exceptionOrNull()

        assertTrue("refused as a format no decoder plays: $failure", failure is UnsupportedSoundFormatException)
        assertEquals("DTS", (failure as UnsupportedSoundFormatException).formatName)
    }

    @Test
    fun soundWithOneDecodableTrackOfTwoIsAccepted() = runTest {
        val uri = Uri.parse("content://media/external/audio/media/12")
        val source = DataSource.toDataSource(context, uri)
        ShadowMediaMetadataRetriever.addMetadata(source, MediaMetadataRetriever.METADATA_KEY_DURATION, "2000")
        ShadowMediaMetadataRetriever.addMetadata(source, MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO, "yes")
        ShadowMediaExtractor.addTrack(source, MediaFormat.createAudioFormat("audio/vnd.dts", 48_000, 6), ByteArray(0))
        ShadowMediaExtractor.addTrack(source, MediaFormat.createAudioFormat("audio/mp4a-latm", 48_000, 2), ByteArray(0))
        val aacOnly = AudioDecoders { it.getString(MediaFormat.KEY_MIME) == "audio/mp4a-latm" }

        val asset = probe(aacOnly).probe(uri.toString(), hint = null).getOrThrow()

        assertEquals(MediaKind.AUDIO, asset.kind)
        assertEquals(2_000_000L, asset.durationUs)
    }

    @Test
    fun fileThatIsNeitherPictureNorSoundFailsTheProbe() = runTest {
        val file = folder.newFile("song.mp3").apply { writeText("not a song") }

        assertTrue(probe.probe(Uri.fromFile(file).toString(), hint = null).isFailure)
    }

    private fun probe(decoders: AudioDecoders) = AndroidMediaProbe(
        context = context,
        ids = IdGenerator { "asset-1" },
        clock = Clock { 99 },
        io = Dispatchers.Unconfined,
        audioDecoders = decoders,
    )

    private fun registerVideo(uri: Uri, width: Int, height: Int, rotation: Int, durationMs: Long, withAudio: Boolean = true) {
        val source = DataSource.toDataSource(context, uri)
        ShadowMediaMetadataRetriever.addMetadata(source, MediaMetadataRetriever.METADATA_KEY_DURATION, "$durationMs")
        ShadowMediaMetadataRetriever.addMetadata(source, MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH, "$width")
        ShadowMediaMetadataRetriever.addMetadata(source, MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT, "$height")
        ShadowMediaMetadataRetriever.addMetadata(source, MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION, "$rotation")
        ShadowMediaMetadataRetriever.addMetadata(source, MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO, "yes")
        ShadowMediaMetadataRetriever.addMetadata(source, MediaMetadataRetriever.METADATA_KEY_MIMETYPE, "video/mp4")
        if (withAudio) {
            ShadowMediaMetadataRetriever.addMetadata(source, MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO, "yes")
        }
        val videoFormat = MediaFormat.createVideoFormat("video/avc", width, height).apply {
            setInteger(MediaFormat.KEY_FRAME_RATE, 30)
        }
        ShadowMediaExtractor.addTrack(source, videoFormat, ByteArray(0))
        if (withAudio) {
            ShadowMediaExtractor.addTrack(source, MediaFormat.createAudioFormat("audio/mp4a-latm", 48_000, 2), ByteArray(0))
        }
    }

    private fun jpeg(width: Int, height: Int, exifOrientation: Int): File {
        val file = folder.newFile("photo.jpg")
        file.outputStream().use { Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        ExifInterface(file).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, exifOrientation.toString())
            saveAttributes()
        }
        return file
    }

    private fun deviceMedia(kind: MediaKind, orientation: Int = 0, durationMs: Long = 0) = DeviceMedia(
        id = 7,
        uri = videoUri.toString(),
        kind = kind,
        displayName = "clip.mp4",
        mimeType = if (kind == MediaKind.VIDEO) "video/mp4" else "image/jpeg",
        durationMs = durationMs,
        width = 1920,
        height = 1080,
        orientation = orientation,
        sizeBytes = 4_096,
        dateTakenMillis = 1_700_000_000_000,
        bucketId = "7",
        bucketName = "Camera",
    )
}
