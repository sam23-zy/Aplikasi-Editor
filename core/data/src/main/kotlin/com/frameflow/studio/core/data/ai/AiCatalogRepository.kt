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
 * The status of every planned AI feature, computed by [resolveAiStatus].
 * Phase 1 implements none of them and has no AI provider configured, so the
 * catalogue honestly reports every feature as in development.
 */
@Singleton
class AiCatalogRepository @Inject constructor() {
    private val implemented: Set<AiFeatureId> = emptySet()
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
