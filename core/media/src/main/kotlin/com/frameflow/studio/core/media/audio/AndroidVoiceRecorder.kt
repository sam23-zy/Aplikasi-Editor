package com.frameflow.studio.core.media.audio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.Process
import android.os.SystemClock
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Records the microphone at 48 kHz (44.1 kHz where 48 is refused), mono, 16-bit, through the
 * phone's noise suppressor when asked, into AAC. Sound is read on a thread of its own; a recording
 * ends by itself at [LIMIT_US] or when the microphone fails, keeping what was recorded.
 */
@Singleton
class AndroidVoiceRecorder @Inject constructor(@param:ApplicationContext private val context: Context) : VoiceRecorder {
    override val canReduceNoise: Boolean get() = NoiseSuppressor.isAvailable()

    override fun start(output: File, reduceNoise: Boolean): RecordingSession {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            throw RecordingException("The microphone permission is not granted")
        }
        val record = openMicrophone()
        val suppressor = if (reduceNoise && NoiseSuppressor.isAvailable()) attachSuppressor(record) else null
        val writer = try {
            AacFileWriter(output, record.sampleRate, channels = 1)
        } catch (e: IOException) {
            close(record, suppressor)
            output.delete()
            throw RecordingException("Cannot write $output", e)
        }
        try {
            record.startRecording()
        } catch (e: IllegalStateException) {
            writer.abort()
            close(record, suppressor)
            throw RecordingException("The microphone did not start", e)
        }
        if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            // Another app has the microphone, as during a call.
            writer.abort()
            close(record, suppressor)
            throw RecordingException("The microphone is in use")
        }
        return Session(output, record, suppressor, writer).also { it.begin() }
    }

    @SuppressLint("MissingPermission") // Checked in start().
    private fun openMicrophone(): AudioRecord {
        for (rate in SAMPLE_RATES) {
            val minimum = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            if (minimum <= 0) continue
            val record = try {
                AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    rate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    maxOf(minimum * 2, rate / 5 * 2),
                )
            } catch (e: IllegalArgumentException) {
                continue
            } catch (e: SecurityException) {
                throw RecordingException("The microphone permission is not granted", e)
            }
            if (record.state == AudioRecord.STATE_INITIALIZED) return record
            record.release()
        }
        throw RecordingException("The microphone cannot be opened")
    }

    private fun attachSuppressor(record: AudioRecord): NoiseSuppressor? = try {
        NoiseSuppressor.create(record.audioSessionId)?.apply { enabled = true }
    } catch (e: RuntimeException) {
        // Recording goes on without it.
        null
    }

    private fun close(record: AudioRecord, suppressor: NoiseSuppressor?) {
        runCatching { suppressor?.release() }
        runCatching { record.stop() }
        record.release()
    }

    private inner class Session(
        private val output: File,
        private val record: AudioRecord,
        private val suppressor: NoiseSuppressor?,
        private val writer: AacFileWriter,
    ) : RecordingSession {
        private val levelState = MutableStateFlow(0f)
        private val elapsedState = MutableStateFlow(0L)
        private val endedState = MutableStateFlow<RecordingEnd?>(null)
        private val result = CompletableDeferred<RecordedAudio?>()

        @Volatile private var stopping = false

        @Volatile private var cancelled = false

        override val level: StateFlow<Float> = levelState.asStateFlow()
        override val elapsedUs: StateFlow<Long> = elapsedState.asStateFlow()
        override val ended: StateFlow<RecordingEnd?> = endedState.asStateFlow()

        fun begin() {
            Thread(::run, "frameflow-recorder").start()
        }

        override suspend fun stop(): RecordedAudio? {
            stopping = true
            return result.await()
        }

        override fun cancel() {
            cancelled = true
            stopping = true
        }

        private fun run() {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            val rate = record.sampleRate
            val limitFrames = LIMIT_US * rate / 1_000_000
            val block = ShortArray(rate / BLOCKS_PER_SECOND)
            var frames = 0L
            var end = RecordingEnd.STOPPED
            var emptySinceMs = 0L
            var blocks = 0
            var silencedChecks = 0
            try {
                while (!stopping) {
                    val read = record.read(block, 0, block.size)
                    if (read < 0) {
                        end = RecordingEnd.FAILED
                        break
                    }
                    if (read == 0) {
                        // Nothing comes: give up after a while.
                        if (emptySinceMs == 0L) emptySinceMs = SystemClock.elapsedRealtime()
                        if (SystemClock.elapsedRealtime() - emptySinceMs > STALL_MS) {
                            end = RecordingEnd.FAILED
                            break
                        }
                        continue
                    }
                    emptySinceMs = 0L
                    // Twice a second: has another app (a call) taken the microphone, leaving only silence?
                    if (++blocks % SILENCE_CHECK_BLOCKS == 0) {
                        silencedChecks = if (isSilencedByTheSystem()) silencedChecks + 1 else 0
                        if (silencedChecks >= 2) {
                            end = RecordingEnd.FAILED
                            break
                        }
                    }
                    val count = minOf(read.toLong(), limitFrames - frames).toInt()
                    writer.write(block, count)
                    frames += count
                    levelState.value = LevelMeter.levelOf(block, count)
                    elapsedState.value = frames * 1_000_000 / rate
                    if (frames >= limitFrames) {
                        end = RecordingEnd.LIMIT_REACHED
                        break
                    }
                }
            } catch (e: Exception) {
                // The encoder or the file failed: keep what can be kept.
                end = RecordingEnd.FAILED
            }
            close(record, suppressor)
            levelState.value = 0f
            val recorded = when {
                cancelled -> {
                    writer.abort()
                    null
                }
                else -> try {
                    val durationUs = writer.finish()
                    if (durationUs > 0) RecordedAudio(output, durationUs) else null
                } catch (e: IOException) {
                    writer.abort()
                    null
                }
            }
            endedState.value = end
            result.complete(recorded)
        }

        private fun isSilencedByTheSystem(): Boolean =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && record.activeRecordingConfiguration?.isClientSilenced == true
    }

    companion object {
        /** The longest recording: 30 minutes. */
        const val LIMIT_US = 30L * 60 * 1_000_000
        private val SAMPLE_RATES = intArrayOf(48_000, 44_100)
        private const val BLOCKS_PER_SECOND = 50
        private const val STALL_MS = 3_000L
        private const val SILENCE_CHECK_BLOCKS = BLOCKS_PER_SECOND / 2
    }
}
