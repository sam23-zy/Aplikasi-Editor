package com.frameflow.studio.core.ai.speech

import android.content.Context
import android.os.Build
import com.frameflow.studio.core.ai.engine.AiFailure
import com.frameflow.studio.core.ai.engine.AiProgress
import com.frameflow.studio.core.ai.engine.HeardResult
import com.frameflow.studio.core.ai.engine.HeardWord
import com.frameflow.studio.core.ai.engine.SpeechLanguage
import com.frameflow.studio.core.ai.engine.SpeechListener
import com.frameflow.studio.core.common.AppLocales
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.media.audio.PcmDecoder
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.media.probe.MediaProbe
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ai.EngineState
import com.frameflow.studio.core.model.hasSound
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.util.Locale
import javax.inject.Inject
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * Listens with ML Kit's on-device speech recognition (Android 12 and later). Sound is cut into
 * 16 kHz windows of at most [SpeechAudio.WINDOW_US], written one at a time to the cache and deleted
 * as soon as it has been heard; each run's folder is removed when it ends, however it ends.
 */
class MlKitSpeechListener internal constructor(
    private val locator: MediaLocator,
    private val probe: MediaProbe,
    private val audio: SpeechAudio,
    private val model: SpeechModel,
    private val cacheDir: File,
    private val phoneLocale: () -> Locale,
    private val io: CoroutineDispatcher,
) : SpeechListener {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        locator: MediaLocator,
        probe: MediaProbe,
        locales: AppLocales,
        @IoDispatcher io: CoroutineDispatcher,
    ) : this(locator, probe, SpeechAudio(DecoderPcm(PcmDecoder(context))), MlKitSpeechModel(), File(context.cacheDir, CACHE_FOLDER), { locales.phone }, io)

    private val supported: Boolean get() = Build.VERSION.SDK_INT >= MIN_SDK

    override suspend fun languages(): List<SpeechLanguage> {
        val tags = SpeechLanguages.offered(phoneLocale())
        if (!supported) return tags.map { SpeechLanguage(it, EngineState.UNAVAILABLE) }
        return tags.map { SpeechLanguage(it, stateOf(it)) }
    }

    override suspend fun download(languageTag: String, onProgress: (Float) -> Unit): EngineState {
        if (!supported) return EngineState.UNAVAILABLE
        val before = stateOf(languageTag)
        if (before == EngineState.READY || before == EngineState.UNAVAILABLE) return before
        try {
            model.download(languageTag).collect { onProgress(it.coerceIn(0f, 1f)) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The state after says what is left: still downloadable when it failed.
        }
        return stateOf(languageTag)
    }

    override suspend fun captions(projectId: String, document: ProjectDocument, languageTag: String, onProgress: (AiProgress) -> Unit): HeardResult {
        if (!supported) return HeardResult.Failed(AiFailure.ENGINE_UNAVAILABLE)
        val items = SpeechItems.of(document).mapNotNull { item -> document.asset(item.assetId)?.let { locator.uriOf(it, projectId) to item } }
        if (items.isEmpty()) return HeardResult.NoSpeech
        if (SpeechItems.totalUs(items.map { it.second }) > SpeechItems.MAX_TOTAL_US) return HeardResult.TooLong
        failureBeforeListening(languageTag, onProgress)?.let { return HeardResult.Failed(it) }
        return listen(items, languageTag, document.durationUs, onProgress)
    }

    override suspend fun transcribe(uri: String, languageTag: String, onProgress: (AiProgress) -> Unit): HeardResult {
        if (!supported) return HeardResult.Failed(AiFailure.ENGINE_UNAVAILABLE)
        val asset = probe.probe(uri).getOrNull() ?: return HeardResult.Failed(AiFailure.UNREADABLE)
        if (!asset.hasSound) return HeardResult.NoSpeech
        val lengthUs = asset.durationUs
        if (lengthUs <= 0) return HeardResult.Failed(AiFailure.UNREADABLE)
        if (lengthUs > SpeechItems.MAX_TOTAL_US) return HeardResult.TooLong
        failureBeforeListening(languageTag, onProgress)?.let { return HeardResult.Failed(it) }
        val whole = SpeechItem(clipId = "", assetId = asset.id, sourceStartUs = 0, sourceEndUs = lengthUs, timelineStartUs = 0, speed = 1f)
        return listen(listOf(uri to whole), languageTag, lengthUs, onProgress)
    }

    /** Why listening in [tag] cannot start, after downloading its model when it is missing; null when it can. */
    private suspend fun failureBeforeListening(tag: String, onProgress: (AiProgress) -> Unit): AiFailure? = when (stateOf(tag)) {
        EngineState.READY -> null
        EngineState.UNAVAILABLE -> AiFailure.ENGINE_UNAVAILABLE
        EngineState.DOWNLOADABLE, EngineState.DOWNLOADING -> {
            onProgress(AiProgress.Downloading(0f))
            val after = download(tag) { onProgress(AiProgress.Downloading(it)) }
            if (after == EngineState.READY) null else AiFailure.DOWNLOAD_FAILED
        }
    }

    private suspend fun stateOf(tag: String): EngineState = try {
        model.state(tag)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        EngineState.UNAVAILABLE
    }

    /** Hears each of [items] (the sound at a URI, and where it goes), window by window. */
    private suspend fun listen(items: List<Pair<String, SpeechItem>>, tag: String, lengthUs: Long, onProgress: (AiProgress) -> Unit): HeardResult {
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
                            model.hear(window.file, tag)
                        } catch (e: CancellationException) {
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
            withContext(io) { run.deleteRecursively() }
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
        /** Android 12: on-device speech recognition's basic mode needs it. */
        const val MIN_SDK = Build.VERSION_CODES.S
        const val CACHE_FOLDER = "speech"
        const val STALE_MILLIS = 60 * 60 * 1000L
    }
}
