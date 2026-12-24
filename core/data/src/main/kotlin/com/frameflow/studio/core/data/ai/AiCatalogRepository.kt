package com.frameflow.studio.core.data.ai

import com.frameflow.studio.core.model.ai.AiFeatureId
import com.frameflow.studio.core.model.ai.AiFeatureState
import com.frameflow.studio.core.model.ai.AiRequirement
import com.frameflow.studio.core.model.ai.resolveAiStatus
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * The status of every planned AI feature, computed by [resolveAiStatus]. Auto Edit and Scene
 * detection are built and run on the phone, measuring pixels and sound; the rest are still being
 * built. No AI provider is configured, so a cloud feature, once built, says it needs one.
 */
@Singleton
class AiCatalogRepository @Inject constructor() {
    private val implemented: Set<AiFeatureId> = setOf(AiFeatureId.AUTO_EDIT, AiFeatureId.SCENE_DETECTION)
    private val configuredProviders: Set<AiRequirement> = emptySet()

    val features: Flow<List<AiFeatureState>> = flowOf(
        AiFeatureId.entries.map { id ->
            AiFeatureState(
                id = id,
                status = resolveAiStatus(
                    implemented = id in implemented,
                    requirement = id.requirement,
                    providerConfigured = AiRequirement.CLOUD_API in configuredProviders,
                ),
            )
        },
    )
}
