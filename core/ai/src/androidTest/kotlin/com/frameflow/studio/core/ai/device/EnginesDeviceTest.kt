package com.frameflow.studio.core.ai.device

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.engine.DefaultAiEngines
import com.frameflow.studio.core.ai.mlkit.PlayModules
import com.frameflow.studio.core.ai.nano.MlKitNanoModel
import com.frameflow.studio.core.ai.nano.NanoMemory
import com.frameflow.studio.core.ai.speech.MlKitSpeechListener
import com.frameflow.studio.core.ai.speech.SpeechLanguages
import com.frameflow.studio.core.ai.voice.AndroidVoiceMaker
import com.frameflow.studio.core.common.AppLocales
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.media.files.MediaDirectories
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.media.probe.AndroidMediaProbe
import com.frameflow.studio.core.model.ai.AiEngine
import com.frameflow.studio.core.model.ai.EngineState
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What each of the phone's engines says it can do, asked one after another and then all at once, as
 * AI Studio and AI on this phone ask. Each answer is logged with how long it took, so a check that
 * takes the app down shows as the last one asked.
 */
@RunWith(AndroidJUnit4::class)
class EnginesDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val root = File(context.cacheDir, "engines-device-test")
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    @After
    fun clear() {
        scope.coroutineContext[Job]?.cancel()
        root.deleteRecursively()
    }

    @Test
    fun everyEngineSaysWhereItStands() = runBlocking {
        val locator = MediaLocator(
            MediaDirectories(File(root, "projects"), File(root, "sounds"), File(root, "fonts"), File(root, "waveforms"), File(root, "analysis"), File(root, "music"), File(root, "art"), File(root, "templates"), File(root, "placeholders")),
        )
        var next = 0
        val probe = AndroidMediaProbe(context, IdGenerator { "engines${++next}" }, Clock.System, Dispatchers.IO)
        val phone = object : AppLocales {
            override val appLanguage: String? = null
            override val phone: Locale = Locale.US
        }
        val nano = MlKitNanoModel()
        val memory = NanoMemory(PreferenceDataStoreFactory.create(scope = scope) { File(root, "ai_cloud.preferences_pb") })
        val installer = PlayModules(context, nano)
        val listener = MlKitSpeechListener(context, locator, probe, phone, Dispatchers.IO)
        val voices = AndroidVoiceMaker(context, locator, probe, Dispatchers.IO, IdGenerator { "voice${++next}" })

        timed("subjects") { installer.status(AiEngine.SUBJECTS) }
        timed("faces") { installer.status(AiEngine.FACES) }
        timed("gemini nano") { nano.status() }
        val languages = timed("speech languages") { listener.languages() }
        timed("voices") {
            try {
                voices.voices().voices.size
            } finally {
                voices.release()
            }
        }
        val states = timed("all at once") { DefaultAiEngines(installer, listener, voices, nano, memory).states() }

        assertEquals(SpeechLanguages.BUILT_IN, languages.map { it.tag })
        assertEquals(AiEngine.entries.toSet(), states.keys)
        assertEquals(EngineState.READY, states.getValue(AiEngine.ANALYSIS).state)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            assertEquals(EngineState.UNAVAILABLE, states.getValue(AiEngine.SPEECH).state)
        }
    }

    private suspend fun <T> timed(what: String, check: suspend () -> T): T {
        Log.w("FfDiag", "engines: asking $what")
        val start = SystemClock.elapsedRealtime()
        val answer = withTimeout(CHECK_MS) { check() }
        Log.w("FfDiag", "engines: $what = $answer in ${SystemClock.elapsedRealtime() - start} ms")
        return answer
    }

    private companion object {
        /** Each check binds to a service of the phone's; one that takes longer than this is stuck. */
        const val CHECK_MS = 60_000L
    }
}
