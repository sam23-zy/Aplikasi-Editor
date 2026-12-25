package com.frameflow.studio.core.ai.voice

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** The phone's text-to-speech engine, as the voice maker uses it. */
internal interface Synthesizer {
    /** Starts the engine when it is not running; false when the phone has none that starts. */
    suspend fun open(): Boolean

    /** The engine's name as the phone shows it; null when it is not running. */
    val engineName: String?

    /** All the engine's voices; empty when it is not running. */
    fun voices(): List<Voice>

    /** Speaks [text] aloud; returns when it ends or is stopped. */
    suspend fun speak(text: String, voice: Voice, rate: Float, pitch: Float)

    /** Writes [text], spoken, into the WAV [file]; false when the engine fails or is stopped. */
    suspend fun toFile(text: String, voice: Voice, rate: Float, pitch: Float, file: File): Boolean

    /** Stops whatever is being spoken or written. */
    fun stop()

    /** Shuts the engine down; [open] starts it again. */
    fun shutdown()
}

/**
 * Android's [TextToSpeech]. One utterance at a time, since speed and pitch belong to the engine
 * rather than to an utterance; each completes through the engine's progress listener.
 */
internal class AndroidSynthesizer(private val context: Context) : Synthesizer {
    private val opening = Mutex()
    private val uttering = Mutex()
    private val pending = ConcurrentHashMap<String, CancellableContinuation<Boolean>>()
    private val nextId = AtomicLong()

    @Volatile
    private var tts: TextToSpeech? = null

    private val listener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit

        override fun onDone(utteranceId: String?) = finish(utteranceId, done = true)

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) = finish(utteranceId, done = false)

        override fun onError(utteranceId: String?, errorCode: Int) = finish(utteranceId, done = false)

        override fun onStop(utteranceId: String?, interrupted: Boolean) = finish(utteranceId, done = false)
    }

    override suspend fun open(): Boolean = opening.withLock {
        if (tts != null) return@withLock true
        val started = CompletableDeferred<Boolean>()
        val engine = try {
            TextToSpeech(context.applicationContext) { status -> started.complete(status == TextToSpeech.SUCCESS) }
        } catch (e: RuntimeException) {
            return@withLock false
        }
        val ready = try {
            withTimeoutOrNull(OPEN_TIMEOUT_MS) { started.await() } ?: false
        } catch (e: CancellationException) {
            engine.shutdown()
            throw e
        }
        if (!ready) {
            engine.shutdown()
            return@withLock false
        }
        engine.setOnUtteranceProgressListener(listener)
        tts = engine
        true
    }

    override val engineName: String?
        get() = tts?.let { engine ->
            runCatching { engine.engines.firstOrNull { it.name == engine.defaultEngine }?.label ?: engine.defaultEngine }.getOrNull()
        }

    override fun voices(): List<Voice> = tts?.let { runCatching { it.voices?.toList() }.getOrNull() }.orEmpty()

    override suspend fun speak(text: String, voice: Voice, rate: Float, pitch: Float) {
        utter(voice, rate, pitch) { engine, id -> engine.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), id) }
    }

    override suspend fun toFile(text: String, voice: Voice, rate: Float, pitch: Float, file: File): Boolean =
        utter(voice, rate, pitch) { engine, id -> engine.synthesizeToFile(text, Bundle(), file, id) } && file.length() > WAV_HEADER_BYTES

    override fun stop() {
        runCatching { tts?.stop() }
    }

    override fun shutdown() {
        val engine = tts ?: return
        tts = null
        runCatching { engine.shutdown() }
        pending.keys.toList().forEach { finish(it, done = false) }
    }

    /** Starts one utterance with [start] and waits for it to end: true when it was spoken through. */
    private suspend fun utter(voice: Voice, rate: Float, pitch: Float, start: (TextToSpeech, String) -> Int): Boolean = uttering.withLock {
        val engine = tts ?: return@withLock false
        if (engine.setVoice(voice) != TextToSpeech.SUCCESS) return@withLock false
        engine.setSpeechRate(rate)
        engine.setPitch(pitch)
        val id = "frameflow-${nextId.incrementAndGet()}"
        suspendCancellableCoroutine { continuation ->
            pending[id] = continuation
            continuation.invokeOnCancellation {
                pending.remove(id)
                runCatching { engine.stop() }
            }
            if (start(engine, id) != TextToSpeech.SUCCESS) finish(id, done = false)
        }
    }

    private fun finish(utteranceId: String?, done: Boolean) {
        pending.remove(utteranceId ?: return)?.resume(done)
    }

    private companion object {
        const val OPEN_TIMEOUT_MS = 15_000L
        const val WAV_HEADER_BYTES = 44L
    }
}
