package com.frameflow.studio.core.ai.mlkit

import android.content.Context
import com.frameflow.studio.core.ai.engine.EngineInstaller
import com.frameflow.studio.core.ai.engine.EngineStatus
import com.frameflow.studio.core.ai.engine.UnavailableReason
import com.frameflow.studio.core.ai.nano.NanoError
import com.frameflow.studio.core.ai.nano.NanoModel
import com.frameflow.studio.core.ai.nano.nanoStatus
import com.frameflow.studio.core.model.ai.AiEngine
import com.frameflow.studio.core.model.ai.EngineState
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.OptionalModuleApi
import com.google.android.gms.common.moduleinstall.InstallStatusListener
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallClient
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Collections
import java.util.EnumSet
import java.util.concurrent.Executor
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred

/**
 * The models Google Play services downloads when an app first needs them: subject segmentation and
 * face detection. Play services that are missing or out of date make them unavailable. Gemini Nano
 * is downloaded by the phone's AICore instead, through [nano]. The other engines are not downloaded
 * here ([AiEngine.ANALYSIS] is always ready).
 */
@Singleton
class PlayModules @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val nano: NanoModel,
) : EngineInstaller {
    private val client: ModuleInstallClient by lazy { ModuleInstall.getClient(context) }
    private val installing: MutableSet<AiEngine> = Collections.synchronizedSet(EnumSet.noneOf(AiEngine::class.java))

    override suspend fun status(engine: AiEngine): EngineStatus = when (engine) {
        AiEngine.ANALYSIS -> EngineStatus(EngineState.READY)
        AiEngine.SPEECH, AiEngine.VOICES -> EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.NOT_SUPPORTED)
        AiEngine.GEMINI_NANO -> nanoStatus(nano.status())
        AiEngine.SUBJECTS, AiEngine.FACES -> when {
            !playServicesReady() -> EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.PLAY_SERVICES_MISSING)
            engine in installing -> EngineStatus(EngineState.DOWNLOADING)
            else -> withModule(engine) { module ->
                try {
                    val available = client.areModulesAvailable(module).awaitResult().areModulesAvailable()
                    EngineStatus(if (available) EngineState.READY else EngineState.DOWNLOADABLE)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.NOT_SUPPORTED)
                }
            }
        }
    }

    override suspend fun install(engine: AiEngine, onProgress: (Float) -> Unit): EngineStatus {
        val before = status(engine)
        if (before.state == EngineState.READY || before.state == EngineState.UNAVAILABLE) return before
        if (engine == AiEngine.GEMINI_NANO) return downloadNano(onProgress)
        installing += engine
        try {
            return withModule(engine) { module -> download(module, onProgress) }
        } finally {
            installing -= engine
        }
    }

    /** Asks Play services to download [module] now; the status after: ready, or still downloadable when it failed. */
    private suspend fun download(module: OptionalModuleApi, onProgress: (Float) -> Unit): EngineStatus {
        val finished = CompletableDeferred<Boolean>()
        val listener = InstallStatusListener { update ->
            update.progressInfo?.let { info ->
                if (info.totalBytesToDownload > 0) onProgress((info.bytesDownloaded.toFloat() / info.totalBytesToDownload).coerceIn(0f, 1f))
            }
            when (update.installState) {
                InstallState.STATE_COMPLETED -> finished.complete(true)
                InstallState.STATE_FAILED, InstallState.STATE_CANCELED -> finished.complete(false)
                else -> Unit
            }
        }
        try {
            val request = ModuleInstallRequest.newBuilder().addApi(module).setListener(listener, Direct).build()
            val response = client.installModules(request).awaitResult()
            val installed = response.areModulesAlreadyInstalled() || finished.await()
            return EngineStatus(if (installed) EngineState.READY else EngineState.DOWNLOADABLE)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return EngineStatus(EngineState.DOWNLOADABLE)
        } finally {
            client.unregisterListener(listener)
        }
    }

    /** Asks AICore for Gemini Nano now: ready, not on this phone after all, or still downloadable when it failed. */
    private suspend fun downloadNano(onProgress: (Float) -> Unit): EngineStatus = when (nano.download(onProgress)) {
        null -> EngineStatus(EngineState.READY)
        NanoError.NOT_AVAILABLE -> EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.NOT_SUPPORTED)
        else -> EngineStatus(EngineState.DOWNLOADABLE)
    }

    private fun playServicesReady(): Boolean =
        GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS

    /** Runs [block] with a client of [engine]'s model, which names its module, closed after. */
    private inline fun <T> withModule(engine: AiEngine, block: (OptionalModuleApi) -> T): T = when (engine) {
        AiEngine.SUBJECTS -> SubjectSegmentation.getClient(subjectOptions()).let { segmenter ->
            try {
                block(segmenter)
            } finally {
                segmenter.close()
            }
        }
        AiEngine.FACES -> FaceDetection.getClient(FaceDetectorOptions.Builder().setContourMode(FaceDetectorOptions.CONTOUR_MODE_ALL).build()).let { detector ->
            try {
                block(detector)
            } finally {
                detector.close()
            }
        }
        AiEngine.ANALYSIS, AiEngine.SPEECH, AiEngine.VOICES, AiEngine.GEMINI_NANO -> throw IllegalArgumentException("$engine is not a Play services module")
    }

    private companion object {
        val Direct = Executor { it.run() }
    }
}
