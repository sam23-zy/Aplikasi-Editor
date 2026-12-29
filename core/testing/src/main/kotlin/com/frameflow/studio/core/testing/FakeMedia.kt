package com.frameflow.studio.core.testing

import com.frameflow.studio.core.media.audio.AudioPreview
import com.frameflow.studio.core.media.audio.RecordedAudio
import com.frameflow.studio.core.media.audio.RecordingEnd
import com.frameflow.studio.core.media.audio.RecordingException
import com.frameflow.studio.core.media.audio.RecordingSession
import com.frameflow.studio.core.media.audio.VoiceRecorder
import com.frameflow.studio.core.media.files.MediaDirectories
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.media.probe.MediaAccess
import com.frameflow.studio.core.media.probe.MediaProbe
import com.frameflow.studio.core.media.store.AudioStoreSource
import com.frameflow.studio.core.media.store.DeviceAudio
import com.frameflow.studio.core.media.store.DeviceMedia
import com.frameflow.studio.core.media.store.MediaStoreSource
import com.frameflow.studio.core.media.thumbnail.ProjectThumbnailGenerator
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.io.IOException

/** A device library held in memory. */
class FakeMediaStoreSource(media: List<DeviceMedia> = emptyList()) : MediaStoreSource {
    val media = MutableStateFlow(media)
    var queries = 0
        private set
    private val changeSignals = MutableSharedFlow<Unit>(extraBufferCapacity = 8)

    override suspend fun query(kinds: Set<MediaKind>, bucketId: String?): List<DeviceMedia> {
        queries++
        return media.value
            .filter { it.kind in kinds && (bucketId == null || it.bucketId == bucketId) }
            .sortedWith(compareByDescending<DeviceMedia> { it.dateTakenMillis }.thenByDescending { it.id })
    }

    override fun changes(): Flow<Unit> = changeSignals

    /** Tells observers the library changed, as MediaStore would. */
    fun notifyChanged() {
        changeSignals.tryEmit(Unit)
    }
}

/** Probes nothing: every URI is readable (built from the gallery's hint) unless listed in [failing] or [failures]. */
class FakeMediaProbe : MediaProbe {
    val failing = mutableSetOf<String>()

    /** URIs whose probe fails with that exception. */
    val failures = mutableMapOf<String, Exception>()
    val probed = mutableListOf<String>()

    /** What a uri reads as, returned as it is; any other uri reads as an asset made from the hint. */
    val assets = mutableMapOf<String, MediaAsset>()
    private var nextId = 0

    override suspend fun probe(uri: String, hint: DeviceMedia?): Result<MediaAsset> {
        probed += uri
        if (uri in failing) return Result.failure(IOException("Cannot read $uri"))
        failures[uri]?.let { return Result.failure(it) }
        assets[uri]?.let { return Result.success(it) }
        val kind = hint?.kind ?: MediaKind.VIDEO
        return Result.success(
            MediaAsset(
                id = "asset${++nextId}",
                uri = uri,
                kind = kind,
                displayName = hint?.displayName ?: uri.substringAfterLast('/'),
                mimeType = hint?.mimeType,
                durationUs = if (kind == MediaKind.VIDEO) (hint?.durationMs?.takeIf { it > 0 } ?: 3_000) * 1_000 else 0,
                width = hint?.width ?: 1920,
                height = hint?.height ?: 1080,
                rotationDegrees = hint?.orientation ?: 0,
            ),
        )
    }
}

class FakeThumbnailGenerator : ProjectThumbnailGenerator {
    val generatedFor = mutableListOf<MediaAsset>()

    override suspend fun generate(asset: MediaAsset, atUs: Long, maxSizePx: Int): ByteArray {
        generatedFor += asset
        return byteArrayOf(1)
    }
}

/** Every URI is readable unless listed in [unreadable]. */
class FakeMediaAccess : MediaAccess {
    val unreadable = mutableSetOf<String>()

    override suspend fun isReadable(uri: String): Boolean = uri !in unreadable
}

fun deviceMedia(
    id: Long,
    kind: MediaKind = MediaKind.VIDEO,
    dateTakenMillis: Long = id,
    durationMs: Long = if (kind == MediaKind.VIDEO) 5_000 else 0,
    bucketId: String? = "camera",
    bucketName: String? = "Camera",
) = DeviceMedia(
    id = id,
    uri = if (kind == MediaKind.VIDEO) "content://media/external/video/media/$id" else "content://media/external/images/media/$id",
    kind = kind,
    displayName = if (kind == MediaKind.VIDEO) "VID_$id.mp4" else "IMG_$id.jpg",
    mimeType = if (kind == MediaKind.VIDEO) "video/mp4" else "image/jpeg",
    durationMs = durationMs,
    width = 1920,
    height = 1080,
    orientation = 0,
    sizeBytes = 1_000,
    dateTakenMillis = dateTakenMillis,
    bucketId = bucketId,
    bucketName = bucketName,
)

/** The app's own locator, finding media the app owns in folders under [root]. */
fun testMediaLocator(root: File): MediaLocator = MediaLocator(
    MediaDirectories(
        projects = File(root, "projects"),
        sounds = File(root, "sounds"),
        fonts = File(root, "fonts"),
        waveforms = File(root, "waveforms"),
        analysis = File(root, "analysis"),
        music = File(root, "music"),
        art = File(root, "assets"),
        templates = File(root, "templates"),
        placeholders = File(root, "placeholders"),
        aiResults = File(root, "ai-results"),
    ),
)

/**
 * A recorder that writes a small stand-in file instead of sound; tests advance and end its sessions
 * by hand. [failToStart] makes the next start fail as a busy microphone would.
 */
class FakeVoiceRecorder(override var canReduceNoise: Boolean = true) : VoiceRecorder {
    var failToStart: Boolean = false

    /** Every start: the file asked for and whether noise was to be reduced. */
    val starts = mutableListOf<Pair<File, Boolean>>()
    var session: FakeRecordingSession? = null
        private set

    override fun start(output: File, reduceNoise: Boolean): RecordingSession {
        if (failToStart) throw RecordingException("The microphone is in use")
        starts += output to reduceNoise
        output.parentFile?.mkdirs()
        output.writeBytes(ByteArray(16))
        return FakeRecordingSession(output).also { session = it }
    }
}

class FakeRecordingSession(private val output: File) : RecordingSession {
    override val level = MutableStateFlow(0f)
    override val elapsedUs = MutableStateFlow(0L)
    override val ended = MutableStateFlow<RecordingEnd?>(null)
    var cancelled = false
        private set

    /** When set, [stop] waits for it, as the recorder waits while it finishes the file. */
    var finishing: CompletableDeferred<Unit>? = null

    /** Records [us] more at [level], as the microphone would. */
    fun advance(us: Long, level: Float = 0.5f) {
        elapsedUs.value += us
        this.level.value = level
    }

    /** Ends by itself, as at the limit or when the microphone fails; what was recorded is kept. */
    fun end(reason: RecordingEnd) {
        ended.value = reason
    }

    override suspend fun stop(): RecordedAudio? {
        if (ended.value == null) ended.value = RecordingEnd.STOPPED
        finishing?.await()
        if (cancelled || elapsedUs.value == 0L) {
            output.delete()
            return null
        }
        return RecordedAudio(output, elapsedUs.value)
    }

    override fun cancel() {
        cancelled = true
        output.delete()
        if (ended.value == null) ended.value = RecordingEnd.STOPPED
    }
}


/** The device's sounds, in the order given (the real source lists the newest first). */
class FakeAudioStoreSource(audio: List<DeviceAudio> = emptyList()) : AudioStoreSource {
    val audio = MutableStateFlow(audio)
    var queries = 0
        private set
    private val changeSignals = MutableSharedFlow<Unit>(extraBufferCapacity = 8)

    override suspend fun query(): List<DeviceAudio> {
        queries++
        return audio.value
    }

    override fun changes(): Flow<Unit> = changeSignals

    /** Tells observers the library changed, as MediaStore would. */
    fun notifyChanged() {
        changeSignals.tryEmit(Unit)
    }
}

fun deviceAudio(
    id: Long,
    title: String = "Track $id",
    artist: String? = "Artist",
    durationMs: Long = 180_000,
    mimeType: String? = "audio/mpeg",
) = DeviceAudio(
    uri = "content://media/external/audio/media/$id",
    title = title,
    artist = artist,
    durationMs = durationMs,
    sizeBytes = 3_000_000,
    mimeType = mimeType,
)

/** Plays nothing; records what it was asked to play. [finish] ends the sound as if it played out. */
class FakeAudioPreview : AudioPreview {
    private val _playing = MutableStateFlow<String?>(null)
    override val playing: StateFlow<String?> = _playing
    val played = mutableListOf<String>()
    var stops = 0
        private set
    var released = false
        private set

    override fun play(uri: String) {
        played += uri
        _playing.value = uri
    }

    override fun stop() {
        stops++
        _playing.value = null
    }

    override fun release() {
        released = true
        _playing.value = null
    }

    fun finish() {
        _playing.value = null
    }
}
