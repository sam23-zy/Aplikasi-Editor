package com.frameflow.studio.core.media.edit

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.storage.StorageManager
import android.system.ErrnoException
import android.system.OsConstants
import androidx.core.net.toUri
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.media.audio.PcmDecoder
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.media.probe.MediaProbe
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.OwnedMedia
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext

/**
 * Reverses with the phone's own codecs. The picture is decoded a group of pictures at a time, last
 * group first ([ReversePlan]), into textures held within a memory budget, and drawn into an H.264
 * encoder last frame first. The sound is decoded whole, its sample frames reversed, and encoded to
 * AAC first, so the muxer has both tracks when the picture's first frame comes out. The copy is
 * written to `<name>.part` and renamed when complete.
 *
 * All GL work happens in one blocking call, so it stays on one thread.
 */
class MediaCodecReverser @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val locator: MediaLocator,
    private val probe: MediaProbe,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : VideoReverser {

    override suspend fun reverse(
        projectId: String,
        asset: MediaAsset,
        fromUs: Long,
        toUs: Long,
        newAssetId: String,
        onProgress: (Float) -> Unit,
    ): MediaAsset = withContext(io) {
        require(fromUs in 0..<toUs) { "Nothing to reverse from $fromUs to $toUs" }
        val file = locator.newProjectFile(projectId, PREFIX, EXTENSION, "${asset.id}-$fromUs-$toUs")
        if (file.exists()) {
            owned(file, newAssetId)?.let { return@withContext it }
            // Not a readable copy after all: it is made again.
            file.delete()
        }
        val part = File(file.parentFile, file.name + PART)
        val job = coroutineContext.job
        try {
            onProgress(0f)
            val source = locator.uriOf(asset, projectId).toUri()
            val scan = scan(source, fromUs, toUs, job)
            val sound = sound(source, scan, job)
            val soundShare = if (sound != null) SOUND_SHARE else 0f
            if (sound != null) onProgress(soundShare)
            picture(source, scan, sound, asset, part, job) { done, total ->
                onProgress(soundShare + (1f - soundShare) * done / total)
            }
            job.ensureActive()
            if (!part.renameTo(file)) throw IOException("The copy could not take its name")
        } catch (e: Throwable) {
            part.delete()
            throw failure(e, part)
        }
        try {
            ensureActive()
            owned(file, newAssetId) ?: throw ReverseException(ReverseException.Reason.ENCODER)
        } catch (e: Throwable) {
            // Cancelled meanwhile, or a copy no one can read: nothing stays under the name.
            file.delete()
            throw e
        }
    }

    /** [file] as a project video with id [id], or null when it cannot be read as one. */
    private suspend fun owned(file: File, id: String): MediaAsset? =
        probe.probe(Uri.fromFile(file).toString()).getOrNull()
            ?.takeIf { it.kind == MediaKind.VIDEO }
            ?.copy(id = id, uri = OwnedMedia.projectUri(file.name))

    /** What the copy is made of: the source's picture track, the frames it shows and where to seek. */
    private class Scan(
        val format: MediaFormat,
        val track: Int,
        /** Presentation times of the frames to reverse, ascending. */
        val frames: LongArray,
        val syncs: LongArray,
        /** How long a frame lasts, from their spacing. */
        val frameUs: Long,
        val hasAudio: Boolean,
        val bitrate: Int?,
    ) {
        val width: Int = format.getInteger(MediaFormat.KEY_WIDTH)
        val height: Int = format.getInteger(MediaFormat.KEY_HEIGHT)

        /** The source span the copy mirrors: from the first frame until the last one ends. */
        val startUs: Long get() = frames.first()
        val endUs: Long get() = frames.last() + frameUs
        val frameRate: Int get() = (1_000_000.0 / frameUs).roundToInt().coerceIn(1, MAX_FRAME_RATE)
    }

    /**
     * The frames shown from [fromUs] until [toUs]: those starting in it, and the one already showing
     * at [fromUs]. Read in decode order from the sync before [fromUs] until past the first sync at
     * or after [toUs] and the frames that come before it.
     */
    private fun scan(source: Uri, fromUs: Long, toUs: Long, job: Job): Scan {
        val extractor = MediaExtractor()
        try {
            try {
                extractor.setDataSource(context, source, null)
            } catch (e: Exception) {
                throw ReverseException(ReverseException.Reason.SOURCE_UNREADABLE, e)
            }
            val formats = (0 until extractor.trackCount).map { extractor.getTrackFormat(it) }
            val track = formats.indexOfFirst { it.mime.startsWith("video/") }
            if (track < 0) throw ReverseException(ReverseException.Reason.SOURCE_UNREADABLE)
            val format = formats[track]
            if (isHdr(format)) throw ReverseException(ReverseException.Reason.HDR)
            extractor.selectTrack(track)
            extractor.seekTo(fromUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val frames = ArrayList<Long>()
            val syncs = ArrayList<Long>()
            var before = Long.MIN_VALUE
            var nextGroup = -1L
            var read = 0
            while (true) {
                val timeUs = extractor.sampleTime
                if (timeUs < 0) break
                val sync = extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0
                if (nextGroup >= 0 && timeUs >= nextGroup) break
                if (nextGroup < 0 && sync && timeUs >= toUs) {
                    // Frames after it in decode order but shown before it still belong to the range.
                    nextGroup = timeUs
                } else {
                    if (sync && timeUs < toUs) syncs += timeUs
                    if (timeUs in fromUs..<toUs) frames += timeUs else if (timeUs < fromUs && timeUs > before) before = timeUs
                }
                extractor.advance()
                if (++read % CANCEL_CHECK_SAMPLES == 0) job.ensureActive()
            }
            if (before != Long.MIN_VALUE && fromUs !in frames) frames += before
            val sorted = frames.distinct().sorted().toLongArray()
            if (sorted.isEmpty()) throw ReverseException(ReverseException.Reason.SOURCE_UNREADABLE)
            val frameUs = if (sorted.size > 1) {
                (sorted.last() - sorted.first()) / (sorted.size - 1)
            } else {
                format.frameRate()?.let { (1_000_000 / it).toLong() } ?: DEFAULT_FRAME_US
            }.coerceAtLeast(MIN_FRAME_US)
            if (format.containsKey(MediaFormat.KEY_ROTATION)) {
                // The copy keeps the source's orientation as a hint; the decoder must not turn the frames.
                format.setInteger(MediaFormat.KEY_ROTATION, 0)
            }
            return Scan(
                format = format,
                track = track,
                frames = sorted,
                syncs = syncs.toLongArray(),
                frameUs = frameUs,
                hasAudio = formats.any { it.mime.startsWith("audio/") },
                bitrate = if (format.containsKey(MediaFormat.KEY_BIT_RATE)) format.getInteger(MediaFormat.KEY_BIT_RATE) else null,
            )
        } finally {
            extractor.release()
        }
    }

    /** The source's sound over the copy's span, reversed and encoded; null when it has none to give. */
    private suspend fun sound(source: Uri, scan: Scan, job: Job): EncodedSound? {
        if (!scan.hasAudio) return null
        val gathered = Gathered()
        val result = PcmDecoder(context).decode(source, scan.startUs, scan.endUs) { samples, count, sampleRate, channels ->
            val pcm = gathered.pcm ?: ReverseSound.Pcm(ReverseSound.channelsOut(channels)).also {
                gathered.pcm = it
                gathered.sampleRate = sampleRate
            }
            pcm.append(samples, count, channels)
        }
        val pcm = gathered.pcm
        // A sound this phone cannot decode, or none in the span, leaves the copy silent like the clip.
        if (result != PcmDecoder.Result.DECODED || pcm == null || pcm.frames == 0) return null
        val frames = ReverseSound.framesIn(scan.startUs, scan.endUs, gathered.sampleRate)
        return encodeAac(pcm.reversed(frames), gathered.sampleRate, pcm.channels, job)
    }

    private class Gathered {
        var pcm: ReverseSound.Pcm? = null
        var sampleRate = 0
    }

    private class EncodedSound(val format: MediaFormat, val packets: List<Packet>)

    private class Packet(val data: ByteArray, val timeUs: Long, val flags: Int)

    private fun encodeAac(pcm: ShortArray, sampleRate: Int, channels: Int, job: Job): EncodedSound {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, ReverseSound.bitrate(sampleRate, channels))
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, AAC_INPUT_BYTES)
        }
        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        try {
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()
            val packets = ArrayList<Packet>()
            var outputFormat: MediaFormat? = null
            val info = MediaCodec.BufferInfo()
            var fed = 0
            var inputDone = false
            var idle = 0
            while (true) {
                job.ensureActive()
                var progressed = false
                if (!inputDone) {
                    val index = encoder.dequeueInputBuffer(TIMEOUT_US)
                    if (index >= 0) {
                        val buffer = encoder.getInputBuffer(index)!!.apply { clear() }.order(ByteOrder.nativeOrder())
                        val samples = minOf(buffer.remaining() / Short.SIZE_BYTES / channels * channels, pcm.size - fed)
                        val timeUs = (fed / channels).toLong() * 1_000_000 / sampleRate
                        if (samples <= 0) {
                            encoder.queueInputBuffer(index, 0, 0, timeUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            buffer.asShortBuffer().put(pcm, fed, samples)
                            encoder.queueInputBuffer(index, 0, samples * Short.SIZE_BYTES, timeUs, 0)
                            fed += samples
                        }
                        progressed = true
                    }
                }
                val index = encoder.dequeueOutputBuffer(info, TIMEOUT_US)
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    outputFormat = encoder.outputFormat
                    progressed = true
                } else if (index >= 0) {
                    if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                        val buffer = encoder.getOutputBuffer(index)!!
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        val data = ByteArray(info.size).also { buffer.get(it) }
                        // The muxer takes only times from zero, rising; some encoders stamp their priming earlier.
                        val timeUs = maxOf(info.presentationTimeUs, packets.lastOrNull()?.let { it.timeUs + 1 } ?: 0L)
                        packets += Packet(data, timeUs, info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME)
                    }
                    encoder.releaseOutputBuffer(index, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                    progressed = true
                }
                idle = if (progressed) 0 else idle + 1
                if (idle > MAX_IDLE_ROUNDS) throw ReverseException(ReverseException.Reason.ENCODER)
            }
            if (packets.isEmpty()) throw ReverseException(ReverseException.Reason.ENCODER)
            return EncodedSound(outputFormat ?: throw ReverseException(ReverseException.Reason.ENCODER), packets)
        } finally {
            runCatching { encoder.stop() }
            encoder.release()
        }
    }

    /** An encoder made ready for the copy, with the size and bitrate it was set up for. */
    private class OpenedEncoder(val codec: MediaCodec, val width: Int, val height: Int, val bitrate: Int)

    private fun picture(
        source: Uri,
        scan: Scan,
        sound: EncodedSound?,
        asset: MediaAsset,
        part: File,
        job: Job,
        progress: (done: Int, total: Int) -> Unit,
    ) {
        var encoder: OpenedEncoder? = null
        var encoderInput: android.view.Surface? = null
        var surfaces: ReverseSurfaces? = null
        var extractor: MediaExtractor? = null
        var decoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        try {
            val opened = openEncoder(scan, asset).also { encoder = it }
            val spanUs = scan.endUs - scan.startUs
            val needBytes = (opened.bitrate.toLong() + (if (sound != null) ReverseSound.MAX_BPS else 0)) / 8 * spanUs / 1_000_000 * 6 / 5 + SPACE_MARGIN_BYTES
            if (freeBytes(part) < needBytes) throw ReverseException(ReverseException.Reason.NO_SPACE)

            val input = opened.codec.createInputSurface().also { encoderInput = it }
            opened.codec.start()
            val gl = ReverseSurfaces(input, opened.width, opened.height).also { surfaces = it }

            val reader = MediaExtractor().also { extractor = it }
            try {
                reader.setDataSource(context, source, null)
            } catch (e: Exception) {
                throw ReverseException(ReverseException.Reason.SOURCE_UNREADABLE, e)
            }
            reader.selectTrack(scan.track)
            val codec = MediaCodec.createDecoderByType(scan.format.mime).also { decoder = it }
            codec.configure(scan.format, gl.decoderSurface, null, 0)
            codec.start()

            val writer = MediaMuxer(part.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4).also { muxer = it }
            writer.setOrientationHint(orientationOf(asset.rotationDegrees))
            val muxing = Muxing(writer, sound)

            val passes = ReversePlan.passes(scan.frames, scan.syncs, ReversePlan.maxFrames(opened.width, opened.height))
            val lastUs = scan.frames.last()
            var emitted = 0
            for ((index, pass) in passes.withIndex()) {
                job.ensureActive()
                reader.seekTo(pass.seekUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                // A decoder flushed before its first output would need its setup data again.
                if (index > 0) codec.flush()
                val kept = decodePass(reader, codec, gl, pass, job)
                // Textures left over by a failure go with the GL context.
                for (frame in kept.asReversed()) {
                    job.ensureActive()
                    gl.emit(frame.texture, (lastUs - frame.timeUs) * 1_000)
                    gl.delete(frame.texture)
                    drain(opened.codec, muxing, endOfStream = false, job)
                    progress(++emitted, scan.frames.size)
                }
            }
            if (emitted == 0) throw ReverseException(ReverseException.Reason.SOURCE_UNREADABLE)
            opened.codec.signalEndOfInputStream()
            drain(opened.codec, muxing, endOfStream = true, job)
            muxing.finish()
        } finally {
            decoder?.let {
                runCatching { it.stop() }
                it.release()
            }
            extractor?.release()
            encoder?.codec?.let {
                runCatching { it.stop() }
                it.release()
            }
            surfaces?.close()
            encoderInput?.release()
            muxer?.let { runCatching { it.release() } }
        }
    }

    private class KeptFrame(val timeUs: Long, val texture: Int)

    /** Decodes from the pass's sync and keeps its frames, in presentation order, until a later frame or the end. */
    private fun decodePass(extractor: MediaExtractor, decoder: MediaCodec, gl: ReverseSurfaces, pass: ReversePass, job: Job): List<KeptFrame> {
        val kept = ArrayList<KeptFrame>()
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var idle = 0
        while (true) {
            job.ensureActive()
            var progressed = false
            if (!inputDone) {
                val index = decoder.dequeueInputBuffer(TIMEOUT_US)
                if (index >= 0) {
                    val size = extractor.readSampleData(decoder.getInputBuffer(index)!!, 0)
                    if (size < 0) {
                        decoder.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        decoder.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                    progressed = true
                }
            }
            val index = decoder.dequeueOutputBuffer(info, TIMEOUT_US)
            if (index >= 0) {
                val timeUs = info.presentationTimeUs
                val end = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                // An empty buffer is no picture (CTS holds decoders to that); only frames of the pass are drawn.
                val keep = info.size != 0 && timeUs in pass.keepFromUs..pass.keepToUs
                decoder.releaseOutputBuffer(index, keep)
                if (keep) {
                    if (!gl.awaitFrame(FRAME_TIMEOUT_MS)) throw ReverseException(ReverseException.Reason.ENCODER)
                    kept += KeptFrame(timeUs, gl.keep())
                }
                if (end || (info.size != 0 && timeUs > pass.keepToUs)) return kept
                progressed = true
            } else if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                progressed = true
            }
            idle = if (progressed) 0 else idle + 1
            if (idle > MAX_IDLE_ROUNDS) throw ReverseException(ReverseException.Reason.ENCODER)
        }
    }

    /** The copy's tracks: the picture's as the encoder gives it, and the sound written alongside up to each frame's time. */
    private class Muxing(private val muxer: MediaMuxer, private val sound: EncodedSound?) {
        private var videoTrack = -1
        private var audioTrack = -1
        private var nextPacket = 0
        private val packetInfo = MediaCodec.BufferInfo()

        var started = false
            private set

        fun start(videoFormat: MediaFormat) {
            videoTrack = muxer.addTrack(videoFormat)
            if (sound != null) audioTrack = muxer.addTrack(sound.format)
            muxer.start()
            started = true
        }

        fun writeVideo(buffer: ByteBuffer, info: MediaCodec.BufferInfo) {
            writeSoundUntil(info.presentationTimeUs)
            muxer.writeSampleData(videoTrack, buffer, info)
        }

        fun finish() {
            check(started) { "The encoder gave no picture" }
            writeSoundUntil(Long.MAX_VALUE)
            muxer.stop()
        }

        private fun writeSoundUntil(timeUs: Long) {
            val packets = sound?.packets ?: return
            while (nextPacket < packets.size && packets[nextPacket].timeUs <= timeUs) {
                val packet = packets[nextPacket++]
                packetInfo.set(0, packet.data.size, packet.timeUs, packet.flags)
                muxer.writeSampleData(audioTrack, ByteBuffer.wrap(packet.data), packetInfo)
            }
        }
    }

    /** Moves what the encoder has finished into the muxer; at the end of the stream, everything. */
    private fun drain(encoder: MediaCodec, muxing: Muxing, endOfStream: Boolean, job: Job) {
        val info = MediaCodec.BufferInfo()
        var idle = 0
        while (true) {
            val index = encoder.dequeueOutputBuffer(info, if (endOfStream) TIMEOUT_US else 0)
            when {
                index == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) return
                    job.ensureActive()
                    if (++idle > MAX_IDLE_ROUNDS) throw ReverseException(ReverseException.Reason.ENCODER)
                }
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (muxing.started) throw ReverseException(ReverseException.Reason.ENCODER)
                    muxing.start(encoder.outputFormat)
                }
                index >= 0 -> {
                    idle = 0
                    val buffer = encoder.getOutputBuffer(index)!!
                    val data = info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0
                    if (data) {
                        if (!muxing.started) throw ReverseException(ReverseException.Reason.ENCODER)
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        muxing.writeVideo(buffer, info)
                    }
                    encoder.releaseOutputBuffer(index, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
            }
        }
    }

    /** The first H.264 encoder, hardware first, that takes a size of the source's shape. */
    private fun openEncoder(scan: Scan, asset: MediaAsset): OpenedEncoder {
        for (info in avcEncoders()) {
            val capabilities = runCatching { info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).videoCapabilities }.getOrNull() ?: continue
            val (width, height) = ReverseOutput.size(scan.width, scan.height) { w, h ->
                runCatching { capabilities.isSizeSupported(w, h) }.getOrDefault(false)
            } ?: continue
            val bitrate = ReverseOutput.bitrate(scan.bitrate, asset.sizeBytes, asset.durationUs, capabilities.bitrateRange.upper)
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, scan.frameRate)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, I_FRAME_INTERVAL_SECONDS)
            }
            val codec = runCatching { MediaCodec.createByCodecName(info.name) }.getOrNull() ?: continue
            try {
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                return OpenedEncoder(codec, width, height, bitrate)
            } catch (e: Exception) {
                codec.release()
            }
        }
        throw ReverseException(ReverseException.Reason.ENCODER)
    }

    private fun avcEncoders(): List<MediaCodecInfo> = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
        .filter { info -> info.isEncoder && info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true) } }
        .sortedBy { if (isHardware(it)) 0 else 1 }

    private fun isHardware(info: MediaCodecInfo): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            info.isHardwareAccelerated
        } else {
            val name = info.name.lowercase()
            !name.startsWith("omx.google.") && !name.startsWith("c2.android.")
        }

    private fun failure(e: Throwable, part: File): Throwable = when (e) {
        is CancellationException, is ReverseException, is Error -> e
        else -> ReverseException(if (isOutOfSpace(e, part)) ReverseException.Reason.NO_SPACE else ReverseException.Reason.ENCODER, e)
    }

    private fun isOutOfSpace(e: Throwable, part: File): Boolean {
        val said = generateSequence(e) { it.cause }.take(8).any {
            it is ErrnoException && it.errno == OsConstants.ENOSPC || it.message.orEmpty().let { m -> "ENOSPC" in m || "No space left" in m }
        }
        return said || freeBytes(part) < SPACE_MARGIN_BYTES
    }

    /** What can still be written beside [file], counting cache the system would clear for it; unknown is plenty. */
    private fun freeBytes(file: File): Long = try {
        val storage = context.getSystemService(StorageManager::class.java)
        storage.getAllocatableBytes(storage.getUuidForPath(file.absoluteFile.parentFile!!))
    } catch (_: Exception) {
        Long.MAX_VALUE
    }

    private companion object {
        const val PREFIX = "reverse"
        const val EXTENSION = "mp4"
        const val PART = ".part"

        /** The share of progress the sound takes: it is done before the picture. */
        const val SOUND_SHARE = 0.1f

        const val TIMEOUT_US = 10_000L
        const val MAX_IDLE_ROUNDS = 500
        const val FRAME_TIMEOUT_MS = 2_500L
        const val CANCEL_CHECK_SAMPLES = 64
        const val AAC_INPUT_BYTES = 16 * 1024
        const val I_FRAME_INTERVAL_SECONDS = 1
        const val DEFAULT_FRAME_US = 33_333L
        const val MIN_FRAME_US = 1_000L
        const val MAX_FRAME_RATE = 240
        const val SPACE_MARGIN_BYTES = 4L * 1024 * 1024

        val MediaFormat.mime: String get() = getString(MediaFormat.KEY_MIME).orEmpty()

        fun MediaFormat.frameRate(): Float? = when {
            !containsKey(MediaFormat.KEY_FRAME_RATE) -> null
            else -> runCatching { getInteger(MediaFormat.KEY_FRAME_RATE).toFloat() }
                .recoverCatching { getFloat(MediaFormat.KEY_FRAME_RATE) }
                .getOrNull()?.takeIf { it > 0f }
        }

        fun isHdr(format: MediaFormat): Boolean {
            if (!format.containsKey(MediaFormat.KEY_COLOR_TRANSFER)) return false
            val transfer = format.getInteger(MediaFormat.KEY_COLOR_TRANSFER)
            return transfer == MediaFormat.COLOR_TRANSFER_ST2084 || transfer == MediaFormat.COLOR_TRANSFER_HLG
        }

        /** The muxer takes only quarter turns. */
        fun orientationOf(degrees: Int): Int = ((degrees % 360 + 360) % 360 + 45) / 90 % 4 * 90
    }
}
