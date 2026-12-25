package com.frameflow.studio.core.data.ai

import com.frameflow.studio.core.ai.engine.AiEngines
import com.frameflow.studio.core.ai.engine.EngineStatus
import com.frameflow.studio.core.ai.engine.UnavailableReason
import com.frameflow.studio.core.model.ai.AiEngine
import com.frameflow.studio.core.model.ai.AiFeatureId
import com.frameflow.studio.core.model.ai.AiFeatureStatus
import com.frameflow.studio.core.model.ai.AiPlace
import com.frameflow.studio.core.model.ai.EngineState
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

class AiCatalogRepositoryTest {
    private val engines = TestAiEngines()

    @Test
    fun analysisFeaturesAreAvailable() = runTest {
        engines.states.keys.filter { it != AiEngine.ANALYSIS }.forEach { engines.states[it] = EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.NOT_SUPPORTED) }

        val features = AiCatalogRepository(engines).features.first()

        assertEquals(AiFeatureId.entries.toList(), features.map { it.id })
        val available = features.filter { it.status == AiFeatureStatus.AVAILABLE }.map { it.id }
        assertEquals(listOf(AiFeatureId.AUTO_EDIT, AiFeatureId.SCENE_DETECTION), available)
    }

    @Test
    fun builtFeaturesFollowTheirEngines() = runTest {
        engines.states[AiEngine.FACES] = EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.PLAY_SERVICES_MISSING)
        engines.states[AiEngine.SUBJECTS] = EngineStatus(EngineState.DOWNLOADABLE)
        // Built here as the test needs, so it holds whichever tools are built in the app.
        val built = setOf(AiFeatureId.SMART_CROP, AiFeatureId.BACKGROUND_REMOVER)

        val features = AiCatalogRepository(engines, built).features.first().associateBy { it.id }

        assertEquals(AiFeatureStatus.NOT_ON_THIS_PHONE, features.getValue(AiFeatureId.SMART_CROP).status)
        assertEquals(AiPlace.ON_DEVICE, features.getValue(AiFeatureId.SMART_CROP).place)
        assertEquals(AiFeatureStatus.AVAILABLE, features.getValue(AiFeatureId.BACKGROUND_REMOVER).status, "downloaded on first use")
        assertEquals(AiFeatureStatus.IN_DEVELOPMENT, features.getValue(AiFeatureId.PORTRAIT_ENHANCEMENT).status, "the same engine, not built yet")
    }

    @Test
    fun unbuiltCloudFeaturesAreInDevelopment() = runTest {
        val features = AiCatalogRepository(engines).features.first().associateBy { it.id }

        for (id in listOf(AiFeatureId.IMAGE_GENERATION, AiFeatureId.VIDEO_GENERATION, AiFeatureId.MUSIC_GENERATION, AiFeatureId.UPSCALING)) {
            assertEquals(AiFeatureStatus.IN_DEVELOPMENT, features.getValue(id).status, "$id")
            assertEquals(AiPlace.CLOUD, features.getValue(id).place, "$id")
        }
        assertEquals(0, features.values.count { it.status == AiFeatureStatus.REQUIRES_API }, "no key is asked for yet")
    }

    @Test
    fun eachCollectionChecksAgain() = runTest {
        val catalogue = AiCatalogRepository(engines, AiCatalogRepository.BUILT_ON_DEVICE + AiFeatureId.VOICEOVER)

        assertEquals(AiFeatureStatus.AVAILABLE, catalogue.features.first().single { it.id == AiFeatureId.VOICEOVER }.status)
        engines.states[AiEngine.VOICES] = EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.NO_OFFLINE_VOICE)
        assertEquals(AiFeatureStatus.NOT_ON_THIS_PHONE, catalogue.features.first().single { it.id == AiFeatureId.VOICEOVER }.status)

        assertEquals(2, engines.checks)
    }
}

/** Every engine ready unless [states] says otherwise; [checks] counts the checks. */
private class TestAiEngines : AiEngines {
    val states: MutableMap<AiEngine, EngineStatus> =
        AiEngine.entries.associateWithTo(mutableMapOf()) { EngineStatus(EngineState.READY) }
    var checks = 0

    override suspend fun states(): Map<AiEngine, EngineStatus> {
        checks++
        return states.toMap()
    }
}
