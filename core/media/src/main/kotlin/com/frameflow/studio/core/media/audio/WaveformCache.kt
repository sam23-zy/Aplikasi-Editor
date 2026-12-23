package com.frameflow.studio.core.media.audio

import android.content.Context
import android.util.LruCache
import androidx.core.net.toUri
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.media.files.MediaDirectories
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.model.MediaAsset
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The waveforms of media, decoded once per file and kept: in memory up to [MEMORY_BYTES], and on
 * disk under [MediaDirectories.waveforms] (a cache, made again if cleared). A file is known by its
 * URI, size and length, so a changed file is decoded afresh. One file is decoded at a time.
 */
@Singleton
class WaveformCache @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dirs: MediaDirectories,
    private val locator: MediaLocator,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : WaveformSource {
    private val memory = object : LruCache<String, Waveform>(MEMORY_BYTES) {
        override fun sizeOf(key: String, value: Waveform): Int = value.peaks.size.coerceAtLeast(1)
    }

    /** Files that opened but had no sound to decode, so they are not tried again this run. */
    private val soundless: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val decoding = Mutex()
    private val decoder = PcmDecoder(context)

    /**
     * The waveform of [asset], of project [projectId]; null when it cannot be decoded (no sound,
     * no decoder for it, not media at all) or cannot be found.
     */
    override suspend fun waveform(asset: MediaAsset, projectId: String): Waveform? {
        val key = keyOf(asset)
        memory.get(key)?.let { return it }
        if (key in soundless) return null
        return withContext(io) {
            decoding.withLock {
                memory.get(key) ?: (read(key) ?: decode(key, asset, projectId)?.also { write(key, it) })
                    ?.also { memory.put(key, it) }
            }
        }
    }

    private suspend fun decode(key: String, asset: MediaAsset, projectId: String): Waveform? {
        val peaks = PeakAccumulator()
        val uri = locator.uriOf(asset, projectId).toUri()
        return when (decoder.decode(uri) { samples, count, rate, channels -> peaks.add(samples, count, rate, channels) }) {
            PcmDecoder.Result.DECODED -> Waveform(peaks.finish())
            PcmDecoder.Result.NO_SOUND -> {
                soundless += key
                null
            }
            // Missing or unreadable may change (a sound made later, a permission given): try again next time.
            PcmDecoder.Result.CANNOT_OPEN -> null
        }
    }

    private fun fileOf(key: String) = File(dirs.waveforms, "$key.peaks")

    private fun read(key: String): Waveform? {
        val file = fileOf(key)
        if (!file.isFile) return null
        return try {
            DataInputStream(file.inputStream().buffered()).use { input ->
                val magic = ByteArray(MAGIC.size).also(input::readFully)
                if (!magic.contentEquals(MAGIC) || input.readByte().toInt() != VERSION) return null
                val peaksPerSecond = input.readShort().toInt()
                val count = input.readInt()
                if (peaksPerSecond <= 0 || count < 0 || count.toLong() != file.length() - HEADER_BYTES) return null
                Waveform(ByteArray(count).also(input::readFully), peaksPerSecond)
            }
        } catch (e: IOException) {
            file.delete()
            null
        }
    }

    private fun write(key: String, waveform: Waveform) {
        try {
            dirs.waveforms.mkdirs()
            val temp = File(dirs.waveforms, "$key.peaks.tmp")
            DataOutputStream(temp.outputStream().buffered()).use { output ->
                output.write(MAGIC)
                output.writeByte(VERSION)
                output.writeShort(waveform.peaksPerSecond)
                output.writeInt(waveform.peaks.size)
                output.write(waveform.peaks)
            }
            if (!temp.renameTo(fileOf(key))) temp.delete()
        } catch (e: IOException) {
            // A cache that cannot be written is decoded again next time.
        }
    }

    private companion object {
        const val MEMORY_BYTES = 4 * 1024 * 1024
        val MAGIC = "FFWV".toByteArray(Charsets.US_ASCII)
        const val VERSION = 1

        /** Magic, version, peaks per second and count. */
        const val HEADER_BYTES = 4 + 1 + 2 + 4

        fun keyOf(asset: MediaAsset): String {
            val digest = MessageDigest.getInstance("SHA-256").digest("${asset.uri}|${asset.sizeBytes}|${asset.durationUs}".toByteArray())
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
