package com.frameflow.studio.feature.export

import com.frameflow.studio.core.media.capabilities.EncoderCatalog
import com.frameflow.studio.core.media.export.SavedKind
import com.frameflow.studio.core.media.export.VideoExportSettings
import com.frameflow.studio.core.media.gl.PixelSize
import com.frameflow.studio.core.media.photo.PhotoSizeOption
import com.frameflow.studio.core.media.photo.PhotoSpec
import com.frameflow.studio.core.model.PhotoFormat
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.VideoCodec
import java.io.File
import kotlin.math.min
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow

/**
 * Encoders that make each codec in [limits] up to the short side its function gives for a frame
 * rate; a codec not in [limits] is absent. By default, H.264 only, up to 2160p at any rate.
 * [software] is what the software encoders alone make; without it there are none.
 */
internal class FakeCatalog(
    private val limits: Map<VideoCodec, (frameRate: Int) -> Int> = mapOf(VideoCodec.H264 to { _ -> 2160 }),
    private val software: FakeCatalog? = null,
    private val bitrates: IntRange = 100_000..100_000_000,
) : EncoderCatalog {
    override fun has(codec: VideoCodec): Boolean = codec in limits

    override fun supports(codec: VideoCodec, width: Int, height: Int, frameRate: Int): Boolean =
        limits[codec]?.let { limit -> min(width, height) <= limit(frameRate) } ?: false

    override fun bitrateRange(codec: VideoCodec): IntRange? = if (has(codec)) bitrates else null

    override fun hasBothKinds(codec: VideoCodec): Boolean = has(codec) && software?.has(codec) == true

    override fun softwareOnly(): EncoderCatalog = software ?: FakeCatalog(emptyMap())
}

internal class FakeServiceStarter : ExportServiceStarter {
    var starts = 0

    override fun start() {
        starts++
    }
}

/** Renders by writing "rendered" into the output; a video then reports what the test sends to [progress]. */
internal class FakeEngine(private val dir: File) : ExportEngine {
    data class VideoRender(val document: ProjectDocument, val offline: Set<String>, val settings: VideoExportSettings)

    data class PhotoRender(val spec: PhotoSpec, val size: PixelSize, val format: PhotoFormat, val quality: Int)

    data class Saved(val content: String, val displayName: String, val mimeType: String, val kind: SavedKind)

    var room = true
    var askedBytes: Long? = null
    var videoFailure: Exception? = null
    var photoFailure: Exception? = null
    var saveFailure: Exception? = null

    /** While set, [save] waits for it before copying, as a copy into the gallery takes a while. */
    var saveGate: CompletableDeferred<Unit>? = null
    val videos = mutableListOf<VideoRender>()
    val photos = mutableListOf<PhotoRender>()
    val outputs = mutableListOf<File>()
    val saved = mutableListOf<Saved>()
    private val channels = mutableListOf<Channel<Int>>()

    /** The running video render's progress; closing it finishes the render. */
    val progress: Channel<Int> get() = channels.last()

    var sizes: List<PhotoSizeOption> = emptyList()
    var sizesFailure: Exception? = null

    override fun workDir(): File = dir

    override fun hasRoomFor(dir: File, bytes: Long): Boolean {
        askedBytes = bytes
        return room
    }

    override fun renderVideo(document: ProjectDocument, offlineAssetIds: Set<String>, settings: VideoExportSettings, output: File): Flow<Int> = flow {
        videos += VideoRender(document, offlineAssetIds, settings)
        outputs += output
        output.writeText("rendered")
        videoFailure?.let { throw it }
        val channel = Channel<Int>(Channel.UNLIMITED).also { channels += it }
        emitAll(channel)
    }

    override suspend fun photoSizes(spec: PhotoSpec): List<PhotoSizeOption> {
        sizesFailure?.let { throw it }
        return sizes
    }

    override suspend fun renderPhoto(spec: PhotoSpec, size: PixelSize, format: PhotoFormat, quality: Int, output: File) {
        photos += PhotoRender(spec, size, format, quality)
        outputs += output
        output.writeText("rendered")
        photoFailure?.let { throw it }
    }

    override suspend fun save(file: File, displayName: String, mimeType: String, kind: SavedKind): String {
        saveGate?.await()
        saveFailure?.let { throw it }
        saved += Saved(file.readText(), displayName, mimeType, kind)
        return "content://saved/${saved.size}"
    }

    override fun folderName(kind: SavedKind): String = when (kind) {
        SavedKind.VIDEO -> "Movies/FRAMEFLOW"
        SavedKind.PHOTO -> "Pictures/FRAMEFLOW"
        SavedKind.AUDIO -> "Music/FRAMEFLOW"
    }
}
