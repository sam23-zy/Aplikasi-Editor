package com.frameflow.studio.core.ai.mlkit

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.engine.EngineStatus
import com.frameflow.studio.core.ai.engine.UnavailableReason
import com.frameflow.studio.core.ai.nano.FakeNanoModel
import com.frameflow.studio.core.ai.nano.NanoError
import com.frameflow.studio.core.model.ai.AiEngine
import com.frameflow.studio.core.model.ai.EngineState
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith

/** Gemini Nano through the installer: AICore downloads it, not Play services. */
@RunWith(AndroidJUnit4::class)
class PlayModulesNanoTest {
    private val nano = FakeNanoModel()
    private val modules = PlayModules(ApplicationProvider.getApplicationContext(), nano)

    @Test
    fun nanoFollowsItsModel() = runTest {
        nano.state = EngineState.DOWNLOADABLE
        assertEquals(EngineStatus(EngineState.DOWNLOADABLE), modules.status(AiEngine.GEMINI_NANO))

        nano.state = EngineState.UNAVAILABLE
        assertEquals(EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.NOT_SUPPORTED), modules.status(AiEngine.GEMINI_NANO))
    }

    @Test
    fun installingNanoDownloadsItWithItsProgress() = runTest {
        nano.state = EngineState.DOWNLOADABLE
        val progress = mutableListOf<Float>()

        assertEquals(EngineStatus(EngineState.READY), modules.install(AiEngine.GEMINI_NANO, progress::add))
        assertEquals(listOf(0.5f, 1f), progress)
        assertEquals(1, nano.downloads)
    }

    @Test
    fun aNanoDownloadThatFailsCanBeTriedAgain() = runTest {
        nano.state = EngineState.DOWNLOADABLE
        nano.downloadError = NanoError.DOWNLOAD_FAILED

        assertEquals(EngineStatus(EngineState.DOWNLOADABLE), modules.install(AiEngine.GEMINI_NANO) {})
    }

    @Test
    fun aNanoTheDownloadFindsMissingIsNotOnThisPhone() = runTest {
        nano.state = EngineState.DOWNLOADABLE
        nano.downloadError = NanoError.NOT_AVAILABLE

        assertEquals(EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.NOT_SUPPORTED), modules.install(AiEngine.GEMINI_NANO) {})
    }

    @Test
    fun aReadyOrMissingNanoIsNotDownloaded() = runTest {
        nano.state = EngineState.READY
        assertEquals(EngineStatus(EngineState.READY), modules.install(AiEngine.GEMINI_NANO) {})

        nano.state = EngineState.UNAVAILABLE
        assertEquals(EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.NOT_SUPPORTED), modules.install(AiEngine.GEMINI_NANO) {})
        assertEquals(0, nano.downloads)
    }
}
