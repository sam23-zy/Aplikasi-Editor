package com.frameflow.studio.core.model

import com.frameflow.studio.core.model.ai.AiFeatureId
import com.frameflow.studio.core.model.ai.AiFeatureStatus
import com.frameflow.studio.core.model.ai.AiRequirement
import com.frameflow.studio.core.model.ai.resolveAiStatus
import kotlin.test.Test
import kotlin.test.assertEquals

class AiStatusTest {
    @Test
    fun notBuilt_isInDevelopment() {
        assertEquals(AiFeatureStatus.IN_DEVELOPMENT, resolveAiStatus(false, AiRequirement.CLOUD_API, false))
        assertEquals(AiFeatureStatus.IN_DEVELOPMENT, resolveAiStatus(false, AiRequirement.ON_DEVICE, false))
    }

    @Test
    fun builtCloudFeatureWithoutProvider_requiresApi() {
        assertEquals(AiFeatureStatus.REQUIRES_API, resolveAiStatus(true, AiRequirement.CLOUD_API, false))
    }

    @Test
    fun builtFeatureThatCanRun_isAvailable() {
        assertEquals(AiFeatureStatus.AVAILABLE, resolveAiStatus(true, AiRequirement.ON_DEVICE, false))
        assertEquals(AiFeatureStatus.AVAILABLE, resolveAiStatus(true, AiRequirement.CLOUD_API, true))
    }

    @Test
    fun catalogueHasTheSixteenPlannedFeatures() {
        assertEquals(16, AiFeatureId.entries.size)
    }
}
