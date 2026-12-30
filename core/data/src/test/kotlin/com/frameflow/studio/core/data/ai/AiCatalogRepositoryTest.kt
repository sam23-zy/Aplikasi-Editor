package com.frameflow.studio.core.data.ai

import app.cash.turbine.test
import com.frameflow.studio.core.ai.engine.AiEngines
import com.frameflow.studio.core.ai.engine.EngineStatus
import com.frameflow.studio.core.ai.engine.UnavailableReason
import com.frameflow.studio.core.model.ai.AiEngine
import com.frameflow.studio.core.model.ai.AiFeatureId
import com.frameflow.studio.core.model.ai.AiFeatureId.CAPTIONS
import com.frameflow.studio.core.model.ai.AiFeatureId.IMAGE_GENERATION
import com.frameflow.studio.core.model.ai.AiFeatureState
import com.frameflow.studio.core.model.ai.AiFeatureStatus
import com.frameflow.studio.core.model.ai.AiPlace
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.AiProviderId.STABILITY
import com.frameflow.studio.core.model.ai.EngineState
import com.frameflow.studio.core.model.ai.KeyState
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

class AiCatalogRepositoryTest {
    private val engines = TestAiEngines()
    private val keys = MutableStateFlow<Map<AiProviderId, KeyState>>(emptyMap())

    private fun catalogue(
        builtOnDevice: Set<AiFeatureId> = AiCatalogRepository.BUILT_ON_DEVICE,
        builtCloud: Set<AiFeatureId> = emptySet(),
    ) = AiCatalogRepository(engines, keys, builtOnDevice, builtCloud)

    private fun List<AiFeatureState>.status(id: AiFeatureId) = single { it.id == id }.status

    private val cloudBuilt = setOf(IMAGE_GENERATION, CAPTIONS)

    @Test
    fun aCloudFeatureWithASavedKeyIsAvailable() = runTest {
        keys.value = mapOf(STABILITY to KeyState.SAVED)

        val features = catalogue(builtCloud = cloudBuilt).features.first()

        assertEquals(AiFeatureStatus.AVAILABLE, features.status(IMAGE_GENERATION))
        assertEquals(AiPlace.CLOUD, features.single { it.id == IMAGE_GENERATION }.place)
    }

    @Test
    fun withoutAKeyItRequiresTheApi() = runTest {
        keys.value = emptyMap()
        assertEquals(AiFeatureStatus.REQUIRES_API, catalogue(builtCloud = cloudBuilt).features.first().status(IMAGE_GENERATION))
    }

    @Test
    fun aKeyToEnterAgainStillRequiresTheApi() = runTest {
        keys.value = mapOf(STABILITY to KeyState.ENTER_AGAIN)
        assertEquals(AiFeatureStatus.REQUIRES_API, catalogue(builtCloud = cloudBuilt).features.first().status(IMAGE_GENERATION))
    }

    @Test
    fun statusesFollowTheKeys() = runTest {
        catalogue(builtCloud = cloudBuilt).features.test {
            assertEquals(AiFeatureStatus.REQUIRES_API, awaitItem().status(IMAGE_GENERATION))
            keys.value = mapOf(STABILITY to KeyState.SAVED)
            assertEquals(AiFeatureStatus.AVAILABLE, awaitItem().status(IMAGE_GENERATION))
            keys.value = emptyMap()
            assertEquals(AiFeatureStatus.REQUIRES_API, awaitItem().status(IMAGE_GENERATION))
        }
    }

    @Test
    fun captionsOnThePhoneStayAvailableWithoutAKey() = runTest {
        keys.value = emptyMap()

        val features = catalogue(builtCloud = cloudBuilt).features.first()

        assertEquals(AiFeatureStatus.AVAILABLE, features.status(CAPTIONS))
        assertEquals(AiPlace.BOTH, features.single { it.id == CAPTIONS }.place)
    }

    @Test
    fun captionsAndSpeechToTextAreBuiltWithGroq() {
        assertTrue(setOf(CAPTIONS, AiFeatureId.SPEECH_TO_TEXT).all { it in AiCatalogRepository.BUILT_CLOUD })
    }

    @Test
    fun objectRemovalIsBuiltWithStability() = runTest {
        assertTrue(AiFeatureId.OBJECT_REMOVAL in AiCatalogRepository.BUILT_CLOUD)
        keys.value = mapOf(STABILITY to KeyState.SAVED)

        val features = catalogue(builtCloud = AiCatalogRepository.BUILT_CLOUD).features.first()

        assertEquals(AiFeatureStatus.AVAILABLE, features.status(AiFeatureId.OBJECT_REMOVAL))
        assertEquals(AiPlace.CLOUD, features.single { it.id == AiFeatureId.OBJECT_REMOVAL }.place)
    }

    @Test
    fun upscalingAndEnhancementAreBuiltWithStability() = runTest {
        assertTrue(AiFeatureId.UPSCALING in AiCatalogRepository.BUILT_CLOUD)
        assertTrue(AiFeatureId.IMAGE_ENHANCEMENT in AiCatalogRepository.BUILT_CLOUD)
        keys.value = mapOf(STABILITY to KeyState.SAVED)

        val features = catalogue(builtCloud = AiCatalogRepository.BUILT_CLOUD).features.first()

        assertEquals(AiFeatureStatus.AVAILABLE, features.status(AiFeatureId.UPSCALING))
        assertEquals(AiFeatureStatus.AVAILABLE, features.status(AiFeatureId.IMAGE_ENHANCEMENT))
    }

    @Test
    fun imageGenerationIsBuiltWithStability() = runTest {
        assertTrue(AiFeatureId.IMAGE_GENERATION in AiCatalogRepository.BUILT_CLOUD)
        keys.value = mapOf(STABILITY to KeyState.SAVED)

        val features = catalogue(builtCloud = AiCatalogRepository.BUILT_CLOUD).features.first()

        assertEquals(AiFeatureStatus.AVAILABLE, features.status(AiFeatureId.IMAGE_GENERATION))
    }

    @Test
    fun musicGenerationIsBuiltWithStability() = runTest {
        assertTrue(AiFeatureId.MUSIC_GENERATION in AiCatalogRepository.BUILT_CLOUD)
        keys.value = mapOf(STABILITY to KeyState.SAVED)

        val features = catalogue(builtCloud = AiCatalogRepository.BUILT_CLOUD).features.first()

        assertEquals(AiFeatureStatus.AVAILABLE, features.status(AiFeatureId.MUSIC_GENERATION))
    }

    @Test
    fun photoToVideoAndVideoGenerationAreBuiltWithGemini() = runTest {
        assertTrue(AiFeatureId.PHOTO_TO_VIDEO in AiCatalogRepository.BUILT_CLOUD)
        assertTrue(AiFeatureId.VIDEO_GENERATION in AiCatalogRepository.BUILT_CLOUD)
        keys.value = mapOf(AiProviderId.GEMINI to KeyState.SAVED)

        val features = catalogue(builtCloud = AiCatalogRepository.BUILT_CLOUD).features.first()

        assertEquals(AiFeatureStatus.AVAILABLE, features.status(AiFeatureId.PHOTO_TO_VIDEO))
        assertEquals(AiFeatureStatus.AVAILABLE, features.status(AiFeatureId.VIDEO_GENERATION))
    }

    @Test
    fun anotherProvidersKeyDoesNotCount() = runTest {
        keys.value = mapOf(AiProviderId.GROQ to KeyState.SAVED, AiProviderId.GEMINI to KeyState.SAVED)
        assertEquals(AiFeatureStatus.REQUIRES_API, catalogue(builtCloud = cloudBuilt).features.first().status(IMAGE_GENERATION))
    }

    @Test
    fun analysisFeaturesAreAvailable() = runTest {
        engines.states.keys.filter { it != AiEngine.ANALYSIS }.forEach { engines.states[it] = EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.NOT_SUPPORTED) }

        val features = catalogue().features.first()

        assertEquals(AiFeatureId.entries.toList(), features.map { it.id })
        val available = features.filter { it.status == AiFeatureStatus.AVAILABLE }.map { it.id }
        assertEquals(listOf(AiFeatureId.SCENE_DETECTION), available)
    }

    @Test
    fun autoEditWithoutKeyOrNanoRequiresApi() = runTest {
        keys.value = emptyMap()
        engines.states[AiEngine.GEMINI_NANO] = EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.NOT_SUPPORTED)

        val autoEdit = catalogue(builtCloud = AiCatalogRepository.BUILT_CLOUD).features.first().single { it.id == AiFeatureId.AUTO_EDIT }

        assertEquals(AiFeatureStatus.REQUIRES_API, autoEdit.status)
        assertEquals(AiPlace.CLOUD, autoEdit.place)
    }

    @Test
    fun autoEditWithAGeminiKeyIsAvailableInTheCloud() = runTest {
        keys.value = mapOf(AiProviderId.GEMINI to KeyState.SAVED)
        engines.states[AiEngine.GEMINI_NANO] = EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.NOT_SUPPORTED)

        val autoEdit = catalogue(builtCloud = AiCatalogRepository.BUILT_CLOUD).features.first().single { it.id == AiFeatureId.AUTO_EDIT }

        assertEquals(AiFeatureStatus.AVAILABLE, autoEdit.status)
        assertEquals(AiPlace.CLOUD, autoEdit.place)
    }

    @Test
    fun autoEditWithNanoDownloadableIsAvailableOnBoth() = runTest {
        keys.value = emptyMap()
        engines.states[AiEngine.GEMINI_NANO] = EngineStatus(EngineState.DOWNLOADABLE)

        val autoEdit = catalogue(builtCloud = AiCatalogRepository.BUILT_CLOUD).features.first().single { it.id == AiFeatureId.AUTO_EDIT }

        assertEquals(AiFeatureStatus.AVAILABLE, autoEdit.status)
        assertEquals(AiPlace.BOTH, autoEdit.place)
    }

    @Test
    fun captionsWithoutSpeechOnThePhoneRunInTheCloud() = runTest {
        keys.value = emptyMap()
        engines.states[AiEngine.SPEECH] = EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.NOT_SUPPORTED)

        val captions = catalogue(builtCloud = cloudBuilt).features.first().single { it.id == CAPTIONS }

        assertEquals(AiFeatureStatus.REQUIRES_API, captions.status)
        assertEquals(AiPlace.CLOUD, captions.place)
    }

    @Test
    fun builtFeaturesFollowTheirEngines() = runTest {
        engines.states[AiEngine.FACES] = EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.PLAY_SERVICES_MISSING)
        engines.states[AiEngine.SUBJECTS] = EngineStatus(EngineState.DOWNLOADABLE)
        // Built here as the test needs, so it holds whichever tools are built in the app.
        val built = setOf(AiFeatureId.SMART_CROP, AiFeatureId.BACKGROUND_REMOVER)

        val features = catalogue(builtOnDevice = built).features.first().associateBy { it.id }

        assertEquals(AiFeatureStatus.NOT_ON_THIS_PHONE, features.getValue(AiFeatureId.SMART_CROP).status)
        assertEquals(AiPlace.ON_DEVICE, features.getValue(AiFeatureId.SMART_CROP).place)
        assertEquals(AiFeatureStatus.AVAILABLE, features.getValue(AiFeatureId.BACKGROUND_REMOVER).status, "downloaded on first use")
        assertEquals(AiFeatureStatus.IN_DEVELOPMENT, features.getValue(AiFeatureId.PORTRAIT_ENHANCEMENT).status, "the same engine, not built yet")
    }

    @Test
    fun unbuiltCloudFeaturesAreInDevelopment() = runTest {
        keys.value = AiProviderId.entries.associateWith { KeyState.SAVED }

        val features = catalogue(builtCloud = emptySet()).features.first().associateBy { it.id }

        for (id in listOf(AiFeatureId.IMAGE_GENERATION, AiFeatureId.VIDEO_GENERATION, AiFeatureId.MUSIC_GENERATION, AiFeatureId.UPSCALING)) {
            assertEquals(AiFeatureStatus.IN_DEVELOPMENT, features.getValue(id).status, "$id")
            assertEquals(AiPlace.CLOUD, features.getValue(id).place, "$id")
        }
        assertEquals(0, features.values.count { it.status == AiFeatureStatus.REQUIRES_API }, "nothing unbuilt asks for a key")
    }

    @Test
    fun eachCollectionChecksAgain() = runTest {
        val catalogue = catalogue(builtOnDevice = AiCatalogRepository.BUILT_ON_DEVICE + AiFeatureId.VOICEOVER)

        assertEquals(AiFeatureStatus.AVAILABLE, catalogue.features.first().single { it.id == AiFeatureId.VOICEOVER }.status)
        engines.states[AiEngine.VOICES] = EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.NO_OFFLINE_VOICE)
        assertEquals(AiFeatureStatus.NOT_ON_THIS_PHONE, catalogue.features.first().single { it.id == AiFeatureId.VOICEOVER }.status)

        assertEquals(2, engines.checks)
    }

    @Test
    fun aKeyChangeChecksTheEnginesAgain() = runTest {
        catalogue(builtCloud = cloudBuilt).features.test {
            awaitItem()
            engines.states[AiEngine.SPEECH] = EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.NOT_SUPPORTED)
            keys.value = mapOf(AiProviderId.GROQ to KeyState.SAVED)
            val after = awaitItem()
            // Speech left the phone, but the saved Groq key keeps captions working in the cloud.
            assertEquals(AiFeatureStatus.AVAILABLE, after.status(CAPTIONS))
            assertEquals(2, engines.checks)
        }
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
