package com.frameflow.studio.core.model

import com.frameflow.studio.core.model.ai.AiCapability
import com.frameflow.studio.core.model.ai.AiEngine
import com.frameflow.studio.core.model.ai.AiFeatureId
import com.frameflow.studio.core.model.ai.AiFeatureStatus
import com.frameflow.studio.core.model.ai.AiPlace
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.EngineState
import com.frameflow.studio.core.model.ai.placeWith
import com.frameflow.studio.core.model.ai.resolveAiStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AiStatusTest {
    @Test
    fun nothingBuiltIsInDevelopment() {
        assertEquals(
            AiFeatureStatus.IN_DEVELOPMENT,
            resolveAiStatus(builtOnDevice = false, builtCloud = false, engine = EngineState.READY, keySaved = true),
        )
    }

    @Test
    fun aReadyDownloadableOrDownloadingEngineIsAvailable() {
        listOf(EngineState.READY, EngineState.DOWNLOADABLE, EngineState.DOWNLOADING).forEach {
            assertEquals(AiFeatureStatus.AVAILABLE, resolveAiStatus(true, false, it, keySaved = false), "$it")
        }
    }

    @Test
    fun anUnavailableEngineWithoutACloudSideIsNotOnThisPhone() {
        assertEquals(AiFeatureStatus.NOT_ON_THIS_PHONE, resolveAiStatus(true, false, EngineState.UNAVAILABLE, keySaved = false))
    }

    @Test
    fun aSavedKeyMakesTheCloudSideAvailable() {
        assertEquals(AiFeatureStatus.AVAILABLE, resolveAiStatus(true, true, EngineState.UNAVAILABLE, keySaved = true))
    }

    @Test
    fun aBuiltCloudSideWithoutAKeyRequiresAnApi() {
        assertEquals(AiFeatureStatus.REQUIRES_API, resolveAiStatus(false, true, null, keySaved = false))
        assertEquals(AiFeatureStatus.REQUIRES_API, resolveAiStatus(true, true, EngineState.UNAVAILABLE, keySaved = false))
    }

    @Test
    fun placesFollowWhatIsBuilt() {
        assertEquals(AiPlace.ON_DEVICE, AiFeatureId.CAPTIONS.placeWith(builtOnDevice = true, builtCloud = false))
        assertEquals(AiPlace.BOTH, AiFeatureId.CAPTIONS.placeWith(builtOnDevice = true, builtCloud = true))
        assertEquals(AiPlace.CLOUD, AiFeatureId.UPSCALING.placeWith(builtOnDevice = false, builtCloud = false))
        assertEquals(AiPlace.BOTH, AiFeatureId.SPEECH_TO_TEXT.placeWith(builtOnDevice = false, builtCloud = false))
        assertEquals(AiPlace.ON_DEVICE, AiFeatureId.VOICEOVER.placeWith(builtOnDevice = false, builtCloud = false))
    }

    @Test
    fun everyCloudCapabilityNamesItsProvider() {
        assertEquals(AiProviderId.STABILITY, AiFeatureId.OBJECT_REMOVAL.cloud?.provider)
        assertEquals(AiProviderId.GROQ, AiCapability.TRANSCRIPTION.provider)
        assertEquals(AiProviderId.GEMINI, AiFeatureId.PHOTO_TO_VIDEO.cloud?.provider)
    }

    @Test
    fun featuresSayWhichEngineRunsThem() {
        assertEquals(AiEngine.FACES, AiFeatureId.SMART_CROP.onDevice)
        assertEquals(AiEngine.SUBJECTS, AiFeatureId.BACKGROUND_REPLACEMENT.onDevice)
        assertEquals(AiEngine.FACES, AiFeatureId.PORTRAIT_ENHANCEMENT.onDevice)
        assertEquals(AiEngine.SPEECH, AiFeatureId.CAPTIONS.onDevice)
        assertEquals(AiEngine.VOICES, AiFeatureId.VOICEOVER.onDevice)
        assertEquals(AiEngine.ANALYSIS, AiFeatureId.SCENE_DETECTION.onDevice)
        assertNull(AiFeatureId.UPSCALING.onDevice)
        assertNull(AiFeatureId.SCENE_DETECTION.cloud)
    }

    @Test
    fun autoEditIsBuiltOnBothSides() {
        assertEquals(AiEngine.GEMINI_NANO, AiFeatureId.AUTO_EDIT.onDevice)
        assertEquals(AiCapability.AUTO_EDIT, AiFeatureId.AUTO_EDIT.cloud)
        assertEquals(AiProviderId.GEMINI, AiCapability.AUTO_EDIT.provider)
    }

    @Test
    fun catalogueHasTheSixteenPlannedFeatures() {
        assertEquals(16, AiFeatureId.entries.size)
    }
}
