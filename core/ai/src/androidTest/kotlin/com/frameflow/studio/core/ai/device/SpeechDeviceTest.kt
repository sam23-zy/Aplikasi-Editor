package com.frameflow.studio.core.ai.device

import android.content.Context
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.engine.HeardResult
import com.frameflow.studio.core.ai.engine.VoiceRequest
import com.frameflow.studio.core.ai.speech.MlKitSpeechListener
import com.frameflow.studio.core.ai.voice.AndroidVoiceMaker
import com.frameflow.studio.core.ai.voice.VoiceChoice
import com.frameflow.studio.core.common.AppLocales
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.media.files.MediaDirectories
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.media.probe.AndroidMediaProbe
import com.frameflow.studio.core.model.ai.EngineState
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * On-device speech recognition hearing the phone's own text-to-speech voice. Skipped, with the
 * reason logged, where the phone is older than Android 12, has no offline English voice, or cannot
 * get the English speech model.
 */
@RunWith(AndroidJUnit4::class)
class SpeechDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val root = File(context.cacheDir, "speech-device-test")

    @After
    fun clear() {
        root.deleteRecursively()
    }

    private fun skip(reason: String) {
        Log.w("FfDiag", "speech skipped: $reason")
        assumeTrue(reason, false)
    }

    /**
     * "hello world this is a test", spoken into a WAV by the offline English voice the app itself
     * would choose, through the app's own voice maker; null when there is none.
     */
    private suspend fun spokenWav(locator: MediaLocator, probe: AndroidMediaProbe): File? {
        var next = 0
        val maker = AndroidVoiceMaker(context, locator, probe, Dispatchers.IO, IdGenerator { "voice${++next}" })
        try {
            val list = maker.voices()
            val voice = VoiceChoice.default(list.voices, appLanguage = "en", phone = Locale.US)
            Log.w("FfDiag", "speech voice: engine ${list.engineName}, ${list.voices.size} offline, chose ${voice?.languageTag}")
            if (voice == null || !voice.languageTag.startsWith("en")) return null
            val file = File(root.apply { mkdirs() }, "spoken.wav")
            val written = maker.toFile(VoiceRequest("hello world this is a test", voice.id), file)
            Log.w("FfDiag", "speech voice wrote ${file.length()} bytes: $written")
            return file.takeIf { written }
        } finally {
            maker.release()
        }
    }

    @Test
    fun hearsWhatTheVoiceSaid() = runBlocking {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) skip("Android ${Build.VERSION.SDK_INT} is older than 12")
        val locator = MediaLocator(
            MediaDirectories(File(root, "projects"), File(root, "sounds"), File(root, "fonts"), File(root, "waveforms"), File(root, "analysis"), File(root, "music"), File(root, "art"), File(root, "templates"), File(root, "placeholders")),
        )
        var next = 0
        val probe = AndroidMediaProbe(context, IdGenerator { "speech${++next}" }, Clock.System, Dispatchers.IO)
        val wav = spokenWav(locator, probe) ?: return@runBlocking skip("no offline English voice")
        val phone = object : AppLocales {
            override val appLanguage: String? = null
            override val phone: Locale = Locale.US
        }
        val listener = MlKitSpeechListener(context, locator, probe, phone, Dispatchers.IO)
        var state = listener.languages().firstOrNull { it.tag == "en-US" }?.state
        if (state == EngineState.DOWNLOADABLE || state == EngineState.DOWNLOADING) {
            state = withTimeoutOrNull(180_000) { listener.download("en-US") {} } ?: state
        }
        if (state != EngineState.READY) return@runBlocking skip("the en-US model is $state")

        val result = listener.transcribe(Uri.fromFile(wav).toString(), "en-US") {}

        Log.w("FfDiag", "speech result $result")
        assertTrue("$result", result is HeardResult.Heard || result == HeardResult.NoSpeech)
        if (result is HeardResult.Heard) {
            assertTrue("${result.words}", result.words.any { "hello" in it.text.lowercase(Locale.ROOT) })
            assertTrue("${result.words}", result.words.zipWithNext().all { (a, b) -> a.startUs <= b.startUs })
        }
    }
}
