package com.frameflow.studio.core.ai.device

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.engine.DefaultAiEngines
import com.frameflow.studio.core.ai.mlkit.PlayModules
import com.frameflow.studio.core.ai.nano.MlKitNanoModel
import com.frameflow.studio.core.ai.nano.NanoMemory
import com.frameflow.studio.core.ai.speech.MlKitSpeechListener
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
 * Gemini Nano runs only on phones with AICore, which no emulator has. On the CI emulators it must
 * read as not on this phone, through the same engines AI Studio and Settings ask. Any other state is
 * logged and fails: the test is never skipped.
 */
@RunWith(AndroidJUnit4::class)
class NanoDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val root = File(context.cacheDir, "nano-device-test")
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    @After
    fun clear() {
        scope.coroutineContext[Job]?.cancel()
        root.deleteRecursively()
    }

    @Test
    fun nanoIsNotOnTheEmulator() = runBlocking {
        val locator = MediaLocator(
            MediaDirectories(File(root, "projects"), File(root, "sounds"), File(root, "fonts"), File(root, "waveforms"), File(root, "analysis"), File(root, "music"), File(root, "art"), File(root, "templates"), File(root, "placeholders")),
        )
        var next = 0
        val probe = AndroidMediaProbe(context, IdGenerator { "nano${++next}" }, Clock.System, Dispatchers.IO)
        val phone = object : AppLocales {
            override val appLanguage: String? = null
            override val phone: Locale = Locale.US
        }
        val nano = MlKitNanoModel()
        val memory = NanoMemory(PreferenceDataStoreFactory.create(scope = scope) { File(root, "ai_cloud.preferences_pb") })
        val engines = DefaultAiEngines(
            PlayModules(context, nano),
            MlKitSpeechListener(context, locator, probe, phone, Dispatchers.IO),
            AndroidVoiceMaker(context, locator, probe, Dispatchers.IO, IdGenerator { "voice${++next}" }),
            nano,
            memory,
        )

        val model = withTimeout(CHECK_MS) { nano.status() }
        val status = withTimeout(CHECK_MS) { engines.states().getValue(AiEngine.GEMINI_NANO) }
        Log.w("FfDiag", "nano: model $model, engines $status on ${Build.MODEL}, API ${Build.VERSION.SDK_INT}")

        assertEquals("Gemini Nano on ${Build.MODEL} (API ${Build.VERSION.SDK_INT}): $status", EngineState.UNAVAILABLE, status.state)
        assertEquals("the model itself", EngineState.UNAVAILABLE, model)
    }

    private companion object {
        /** A check that takes longer than this is stuck. */
        const val CHECK_MS = 60_000L
    }
}
