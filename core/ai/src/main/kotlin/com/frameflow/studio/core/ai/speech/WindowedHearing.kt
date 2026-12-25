package com.frameflow.studio.core.ai.speech

import com.frameflow.studio.core.ai.cloud.CloudRefusedException
import com.frameflow.studio.core.ai.engine.AiFailure
import com.frameflow.studio.core.ai.engine.AiProgress
import com.frameflow.studio.core.ai.engine.HeardResult
import com.frameflow.studio.core.ai.engine.HeardWord
import java.io.File
import java.io.IOException
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * The listening loop the phone's recogniser and the cloud share: each item's sound is cut into
 * 16 kHz windows written one at a time to a run folder in [cacheDir], heard, and deleted as soon as
 * it has been heard. The run folder is removed when the run ends, however it ends (a cancel too).
 */
internal class WindowedHearing(
    private val audio: SpeechAudio,
    private val cacheDir: File,
    private val io: CoroutineDispatcher,
) {
    /**
     * Hears each of [items] (the sound at a URI, and where it goes) with [hearWindow]. A
     * [CloudRefusedException] from it passes through; any other failure gives
     * [AiFailure.ENGINE_FAILED].
     */
    suspend fun hear(
        items: List<Pair<String, SpeechItem>>,
        lengthUs: Long,
        onProgress: (AiProgress) -> Unit,
        hearWindow: suspend (File) -> List<TimedText>,
    ): HeardResult {
        val run = withContext(io) { newRunFolder() } ?: return HeardResult.Failed(AiFailure.NO_SPACE)
        try {
            val words = mutableListOf<HeardWord>()
            items.forEachIndexed { i, (uri, item) ->
                val report = { fraction: Float -> onProgress(AiProgress.Working(fraction.coerceIn(0f, 1f), part = i + 1, of = items.size)) }
                report(0f)
                var windowStartUs = item.sourceStartUs
                while (windowStartUs < item.sourceEndUs) {
                    val windowEndUs = min(item.sourceEndUs, windowStartUs + audio.windowUs)
                    val doneUs = windowStartUs - item.sourceStartUs
                    val windows = try {
                        withContext(io) {
                            audio.windows(uri, windowStartUs, windowEndUs, run) { f ->
                                // Reading the sound is the first half of each window's work.
                                report((doneUs + f * (windowEndUs - windowStartUs) / 2) / item.sourceLengthUs)
                            }
                        }
                    } catch (e: IOException) {
                        return HeardResult.Failed(AiFailure.NO_SPACE)
                    } ?: return HeardResult.Failed(AiFailure.UNREADABLE)
                    for (window in windows) {
                        val heard = try {
                            hearWindow(window.file)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: CloudRefusedException) {
                            throw e
                        } catch (e: Exception) {
                            return HeardResult.Failed(AiFailure.ENGINE_FAILED)
                        } finally {
                            window.file.delete()
                        }
                        words += WordTiming.timeline(heard, windowStartUs = doneUs + window.startUs, item = item)
                    }
                    windowStartUs = windowEndUs
                    report((windowStartUs - item.sourceStartUs).toFloat() / item.sourceLengthUs)
                }
                report(1f)
            }
            if (words.isEmpty()) return HeardResult.NoSpeech
            return HeardResult.Heard(words.sortedBy { it.startUs }, lengthUs)
        } finally {
            // NonCancellable: a cancelled run still removes its folder.
            withContext(NonCancellable + io) { run.deleteRecursively() }
        }
    }

    /** A new folder for one run's windows; folders an earlier run left (a crash) are removed first. */
    private fun newRunFolder(): File? {
        cacheDir.listFiles()?.forEach { old ->
            if (System.currentTimeMillis() - old.lastModified() > STALE_MILLIS) old.deleteRecursively()
        }
        val run = File(cacheDir, "run-${System.nanoTime()}")
        return run.takeIf { it.mkdirs() }
    }

    private companion object {
        const val STALE_MILLIS = 60 * 60 * 1000L
    }
}
