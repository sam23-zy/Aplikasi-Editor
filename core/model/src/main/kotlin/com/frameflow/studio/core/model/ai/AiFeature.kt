package com.frameflow.studio.core.model.ai

enum class AiCategory { VIDEO, PHOTO, AUDIO_SPEECH, GENERATIVE }

/** The parts of the phone that run a feature without the internet. */
enum class AiEngine { ANALYSIS, SUBJECTS, FACES, SPEECH, VOICES, GEMINI_NANO }

/** A cloud provider the person can connect with their own key. */
enum class AiProviderId(val displayName: String) {
    GROQ("Groq"),
    STABILITY("Stability AI"),
    GEMINI("Google Gemini API"),
}

/** What a cloud provider does for a feature, and which provider does it. */
enum class AiCapability(val provider: AiProviderId) {
    TRANSCRIPTION(AiProviderId.GROQ),
    IMAGE_EDIT(AiProviderId.STABILITY),
    IMAGE_GENERATION(AiProviderId.STABILITY),
    MUSIC_GENERATION(AiProviderId.STABILITY),
    VIDEO_GENERATION(AiProviderId.GEMINI),
    AUTO_EDIT(AiProviderId.GEMINI),
}

/**
 * Every AI feature in the product plan: the engine that runs it on the phone, the cloud capability
 * that runs it with the person's key, and the phase that builds it. A feature can have either side
 * or both.
 */
enum class AiFeatureId(
    val category: AiCategory,
    val onDevice: AiEngine?,
    val cloud: AiCapability?,
    val targetPhase: Int,
) {
    AUTO_EDIT(AiCategory.VIDEO, AiEngine.GEMINI_NANO, AiCapability.AUTO_EDIT, 8),
    SCENE_DETECTION(AiCategory.VIDEO, AiEngine.ANALYSIS, null, 5),
    SMART_CROP(AiCategory.VIDEO, AiEngine.FACES, null, 6),
    CAPTIONS(AiCategory.VIDEO, AiEngine.SPEECH, AiCapability.TRANSCRIPTION, 6),
    BACKGROUND_REMOVER(AiCategory.PHOTO, AiEngine.SUBJECTS, null, 6),
    BACKGROUND_REPLACEMENT(AiCategory.PHOTO, AiEngine.SUBJECTS, null, 6),
    IMAGE_ENHANCEMENT(AiCategory.PHOTO, null, AiCapability.IMAGE_EDIT, 6),
    UPSCALING(AiCategory.PHOTO, null, AiCapability.IMAGE_EDIT, 6),
    OBJECT_REMOVAL(AiCategory.PHOTO, null, AiCapability.IMAGE_EDIT, 6),
    PORTRAIT_ENHANCEMENT(AiCategory.PHOTO, AiEngine.FACES, null, 6),
    SPEECH_TO_TEXT(AiCategory.AUDIO_SPEECH, AiEngine.SPEECH, AiCapability.TRANSCRIPTION, 6),
    VOICEOVER(AiCategory.AUDIO_SPEECH, AiEngine.VOICES, null, 6),
    MUSIC_GENERATION(AiCategory.AUDIO_SPEECH, null, AiCapability.MUSIC_GENERATION, 6),
    IMAGE_GENERATION(AiCategory.GENERATIVE, null, AiCapability.IMAGE_GENERATION, 6),
    PHOTO_TO_VIDEO(AiCategory.GENERATIVE, null, AiCapability.VIDEO_GENERATION, 6),
    VIDEO_GENERATION(AiCategory.GENERATIVE, null, AiCapability.VIDEO_GENERATION, 6),
}

enum class AiFeatureStatus { AVAILABLE, IN_DEVELOPMENT, REQUIRES_API, NOT_ON_THIS_PHONE }

/** Whether an on-phone engine can run now, after a download, or not at all. */
enum class EngineState { READY, DOWNLOADABLE, DOWNLOADING, UNAVAILABLE }

/** Where a feature runs, as the AI Studio row says it. */
enum class AiPlace { ON_DEVICE, CLOUD, BOTH }

data class AiFeatureState(val id: AiFeatureId, val status: AiFeatureStatus, val place: AiPlace)

/**
 * The status of a feature, in this order: nothing built is in development; a built on-device side
 * whose engine can run (now or after a download) is available; a built cloud side with a saved key
 * is available; a built cloud side without one requires an API; anything else is built but cannot
 * run on this phone.
 */
fun resolveAiStatus(
    builtOnDevice: Boolean,
    builtCloud: Boolean,
    engine: EngineState?,
    keySaved: Boolean,
): AiFeatureStatus = when {
    !builtOnDevice && !builtCloud -> AiFeatureStatus.IN_DEVELOPMENT
    builtOnDevice && engine != null && engine != EngineState.UNAVAILABLE -> AiFeatureStatus.AVAILABLE
    builtCloud && keySaved -> AiFeatureStatus.AVAILABLE
    builtCloud -> AiFeatureStatus.REQUIRES_API
    else -> AiFeatureStatus.NOT_ON_THIS_PHONE
}

/**
 * Where the feature runs, from the sides that are built; with nothing built yet, from the sides it
 * declares.
 */
fun AiFeatureId.placeWith(builtOnDevice: Boolean, builtCloud: Boolean): AiPlace = when {
    builtOnDevice && builtCloud -> AiPlace.BOTH
    builtOnDevice -> AiPlace.ON_DEVICE
    builtCloud -> AiPlace.CLOUD
    onDevice != null && cloud != null -> AiPlace.BOTH
    cloud == null -> AiPlace.ON_DEVICE
    else -> AiPlace.CLOUD
}
