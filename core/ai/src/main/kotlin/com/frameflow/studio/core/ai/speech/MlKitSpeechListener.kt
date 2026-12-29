package com.frameflow.studio.core.ai.speech

import android.content.Context
import android.os.Build
import com.frameflow.studio.core.ai.engine.AiFailure
import com.frameflow.studio.core.ai.engine.AiProgress
import com.frameflow.studio.core.ai.engine.HeardResult
import com.frameflow.studio.core.ai.engine.SpeechLanguage
import com.frameflow.studio.core.ai.engine.SpeechListener
import com.frameflow.studio.core.common.AppLocales
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.media.audio.PcmDecoder
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.media.files.cacheFolder
import com.frameflow.studio.core.media.probe.MediaProbe
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ai.EngineState
import com.frameflow.studio.core.model.hasSound
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher

/**
 * Listens with ML Kit's on-device speech recognition (Android 12 and later), through the
 * [WindowedHearing] loop: 16 kHz windows of at most [SpeechAudio.WINDOW_US], each deleted as soon as
 * it has been heard, in a run folder removed when the run ends, however it ends.
 */
class MlKitSpeechListener internal constructor(
    private val locator: MediaLocator,
    private val probe: MediaProbe,
    audio: SpeechAudio,
    private val model: SpeechModel,
    cacheDir: File,
    private val phoneLocale: () -> Locale,
    io: CoroutineDispatcher,
) : SpeechListener {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        locator: MediaLocator,
        probe: MediaProbe,
        locales: AppLocales,
        @IoDispatcher io: CoroutineDispatcher,
    ) : this(locator, probe, SpeechAudio(DecoderPcm(PcmDecoder(context))), MlKitSpeechModel(), File(context.cacheFolder(), CACHE_FOLDER), { locales.phone }, io)

    private val supported: Boolean get() = Build.VERSION.SDK_INT >= MIN_SDK

    private val hearing = WindowedHearing(audio, cacheDir, io)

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
    private suspend fun listen(items: List<Pair<String, SpeechItem>>, tag: String, lengthUs: Long, onProgress: (AiProgress) -> Unit): HeardResult =
        hearing.hear(items, lengthUs, onProgress) { wav -> model.hear(wav, tag) }

    private companion object {
        /** Android 12: on-device speech recognition's basic mode needs it. */
        const val MIN_SDK = Build.VERSION_CODES.S
        const val CACHE_FOLDER = "speech"
    }
}
