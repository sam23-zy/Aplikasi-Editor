package com.frameflow.studio.core.data.ai

import com.frameflow.studio.core.model.ai.AiFeatureId
import com.frameflow.studio.core.model.ai.AiFeatureStatus
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

class AiCatalogRepositoryTest {
    @Test
    fun phaseOne_listsEveryFeatureAsInDevelopment() = runTest {
        val features = AiCatalogRepository().features.first()

        assertEquals(AiFeatureId.entries.toList(), features.map { it.id })
        assertEquals(setOf(AiFeatureStatus.IN_DEVELOPMENT), features.map { it.status }.toSet())
    }
}
