package com.frameflow.studio.core.data.ai

import com.frameflow.studio.core.model.ai.AiFeatureId
import com.frameflow.studio.core.model.ai.AiFeatureStatus
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

class AiCatalogRepositoryTest {
    @Test
    fun autoEditAndSceneDetectionAreAvailable() = runTest {
        val features = AiCatalogRepository().features.first()

        assertEquals(AiFeatureId.entries.toList(), features.map { it.id })
        val available = features.filter { it.status == AiFeatureStatus.AVAILABLE }.map { it.id }
        assertEquals(listOf(AiFeatureId.AUTO_EDIT, AiFeatureId.SCENE_DETECTION), available)
        val rest = features.filter { it.id !in available }
        assertEquals(setOf(AiFeatureStatus.IN_DEVELOPMENT), rest.map { it.status }.toSet(), "the rest are still being built")
    }
}
