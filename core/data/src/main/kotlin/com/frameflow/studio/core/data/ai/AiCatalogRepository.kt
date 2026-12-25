package com.frameflow.studio.core.data.ai

import com.frameflow.studio.core.ai.engine.AiEngines
import com.frameflow.studio.core.model.ai.AiFeatureId
import com.frameflow.studio.core.model.ai.AiFeatureState
import com.frameflow.studio.core.model.ai.placeWith
import com.frameflow.studio.core.model.ai.resolveAiStatus
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * The status and place of every planned AI feature, computed by [resolveAiStatus] from what is
 * built and what the phone's engines can do, checked again each time the list is collected. The
 * features in [builtOnDevice] run on the phone; no cloud side is built yet, so no key is asked for.
 */
@Singleton
class AiCatalogRepository internal constructor(
    private val engines: AiEngines,
    private val builtOnDevice: Set<AiFeatureId>,
) {
    @Inject
    constructor(engines: AiEngines) : this(engines, BUILT_ON_DEVICE)

    private val builtCloud: Set<AiFeatureId> = emptySet()

    val features: Flow<List<AiFeatureState>> = flow {
        val states = engines.states()
        emit(
            AiFeatureId.entries.map { id ->
                val onDevice = id in builtOnDevice
                val cloud = id in builtCloud
                AiFeatureState(
                    id = id,
                    status = resolveAiStatus(
                        builtOnDevice = onDevice,
                        builtCloud = cloud,
                        engine = id.onDevice?.let { states[it]?.state },
                        keySaved = false,
                    ),
                    place = id.placeWith(builtOnDevice = onDevice, builtCloud = cloud),
                )
            },
        )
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
    }
}
