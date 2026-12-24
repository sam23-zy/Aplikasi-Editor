package com.frameflow.studio.core.data.ai

import com.frameflow.studio.core.model.ai.AiEngine
import com.frameflow.studio.core.model.ai.AiFeatureId
import com.frameflow.studio.core.model.ai.AiFeatureState
import com.frameflow.studio.core.model.ai.EngineState
import com.frameflow.studio.core.model.ai.placeWith
import com.frameflow.studio.core.model.ai.resolveAiStatus
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * The status and place of every planned AI feature, computed by [resolveAiStatus]. Auto Edit and
 * Scene detection are built and run on the phone, measuring pixels and sound; the rest are still
 * being built. No cloud side is built yet, so no key is asked for.
 */
@Singleton
class AiCatalogRepository @Inject constructor() {
    private val builtOnDevice: Set<AiFeatureId> = setOf(AiFeatureId.AUTO_EDIT, AiFeatureId.SCENE_DETECTION)
    private val builtCloud: Set<AiFeatureId> = emptySet()

    val features: Flow<List<AiFeatureState>> = flowOf(
        AiFeatureId.entries.map { id ->
            val onDevice = id in builtOnDevice
            val cloud = id in builtCloud
            AiFeatureState(
                id = id,
                status = resolveAiStatus(
                    builtOnDevice = onDevice,
                    builtCloud = cloud,
                    engine = if (id.onDevice == AiEngine.ANALYSIS) EngineState.READY else null,
                    keySaved = false,
                ),
                place = id.placeWith(builtOnDevice = onDevice, builtCloud = cloud),
            )
        },
    )
}
