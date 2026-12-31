package com.frameflow.studio.core.data.ai

import com.frameflow.studio.core.ai.cloud.KeyVault
import com.frameflow.studio.core.ai.engine.AiEngines
import com.frameflow.studio.core.model.ai.AiFeatureId
import com.frameflow.studio.core.model.ai.AiFeatureState
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.EngineState
import com.frameflow.studio.core.model.ai.KeyState
import com.frameflow.studio.core.model.ai.placeWith
import com.frameflow.studio.core.model.ai.resolveAiStatus
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * The status and place of every planned AI feature, computed by [resolveAiStatus] from what is
 * built, what the phone's engines can do and which keys are saved. The engines are checked again
 * each time the list is collected and each time the keys change. The features in [builtOnDevice]
 * run on the phone, those in [builtCloud] with the person's key; a key to enter again counts as
 * no key. A feature's on-phone side counts toward its place only when its engine is on this phone
 * (not unavailable), so a feature whose engine is missing reads as running in the cloud.
 */
@Singleton
class AiCatalogRepository internal constructor(
    private val engines: AiEngines,
    private val keys: Flow<Map<AiProviderId, KeyState>>,
    private val builtOnDevice: Set<AiFeatureId>,
    private val builtCloud: Set<AiFeatureId>,
) {
    @Inject
    constructor(engines: AiEngines, vault: KeyVault) : this(engines, vault.states, BUILT_ON_DEVICE, BUILT_CLOUD)

    val features: Flow<List<AiFeatureState>> = keys.distinctUntilChanged().map { saved ->
        val states = engines.states()
        AiFeatureId.entries.map { id ->
            val onDevice = id in builtOnDevice
            val cloud = id in builtCloud
            val engineState = id.onDevice?.let { states[it]?.state }
            AiFeatureState(
                id = id,
                status = resolveAiStatus(
                    builtOnDevice = onDevice,
                    builtCloud = cloud,
                    engine = engineState,
                    keySaved = id.cloud?.let { saved[it.provider] == KeyState.SAVED } == true,
                ),
                place = id.placeWith(
                    builtOnDevice = onDevice && engineState != null && engineState != EngineState.UNAVAILABLE,
                    builtCloud = cloud,
                ),
            )
        }
    }

    companion object {
        /** The features whose on-phone side is built: each tool adds its own. */
        val BUILT_ON_DEVICE: Set<AiFeatureId> = setOf(
            AiFeatureId.AUTO_EDIT,
            AiFeatureId.SCENE_DETECTION,
            AiFeatureId.SMART_CROP,
            AiFeatureId.CAPTIONS,
            AiFeatureId.BACKGROUND_REMOVER,
            AiFeatureId.BACKGROUND_REPLACEMENT,
            AiFeatureId.PORTRAIT_ENHANCEMENT,
            AiFeatureId.SPEECH_TO_TEXT,
            AiFeatureId.VOICEOVER,
        )

        /**
         * The features whose cloud side is built and has a service to call: each cloud tool adds
         * its own. Erase (object removal), Upscale, Enhance and image generation called Stability
         * AI's image API, which closed on 10 December 2026; photo to video and video generation
         * called Veo, which the Gemini API no longer has. They read as in development until they
         * are built again on models that are there.
         */
        val BUILT_CLOUD: Set<AiFeatureId> = setOf(
            AiFeatureId.CAPTIONS,
            AiFeatureId.SPEECH_TO_TEXT,
            AiFeatureId.MUSIC_GENERATION,
            AiFeatureId.AUTO_EDIT,
        )
    }
}
