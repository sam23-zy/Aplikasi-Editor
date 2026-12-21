package com.frameflow.studio.core.model.ai

enum class AiCategory { VIDEO, PHOTO, AUDIO_SPEECH, GENERATIVE }

/** Where a feature runs: on the phone, or through a connected cloud provider. */
enum class AiRequirement { ON_DEVICE, CLOUD_API }

/** Every AI feature in the product plan, with the phase that builds it. */
enum class AiFeatureId(
    val category: AiCategory,
    val requirement: AiRequirement,
    val targetPhase: Int,
) {
    AUTO_EDIT(AiCategory.VIDEO, AiRequirement.ON_DEVICE, 5),
    SCENE_DETECTION(AiCategory.VIDEO, AiRequirement.ON_DEVICE, 5),
    SMART_CROP(AiCategory.VIDEO, AiRequirement.ON_DEVICE, 6),
    CAPTIONS(AiCategory.VIDEO, AiRequirement.CLOUD_API, 6),
    BACKGROUND_REMOVER(AiCategory.PHOTO, AiRequirement.ON_DEVICE, 6),
    BACKGROUND_REPLACEMENT(AiCategory.PHOTO, AiRequirement.ON_DEVICE, 6),
    IMAGE_ENHANCEMENT(AiCategory.PHOTO, AiRequirement.CLOUD_API, 6),
    UPSCALING(AiCategory.PHOTO, AiRequirement.CLOUD_API, 6),
    OBJECT_REMOVAL(AiCategory.PHOTO, AiRequirement.CLOUD_API, 6),
    PORTRAIT_ENHANCEMENT(AiCategory.PHOTO, AiRequirement.CLOUD_API, 6),
    SPEECH_TO_TEXT(AiCategory.AUDIO_SPEECH, AiRequirement.CLOUD_API, 6),
    VOICEOVER(AiCategory.AUDIO_SPEECH, AiRequirement.ON_DEVICE, 6),
    MUSIC_GENERATION(AiCategory.AUDIO_SPEECH, AiRequirement.CLOUD_API, 6),
    IMAGE_GENERATION(AiCategory.GENERATIVE, AiRequirement.CLOUD_API, 6),
    PHOTO_TO_VIDEO(AiCategory.GENERATIVE, AiRequirement.CLOUD_API, 6),
    VIDEO_GENERATION(AiCategory.GENERATIVE, AiRequirement.CLOUD_API, 6),
}

enum class AiFeatureStatus { AVAILABLE, IN_DEVELOPMENT, REQUIRES_API }

data class AiFeatureState(val id: AiFeatureId, val status: AiFeatureStatus)

/**
 * Not built yet → in development; built but needing a cloud provider that is
 * not configured → requires API; otherwise available.
 */
fun resolveAiStatus(
    implemented: Boolean,
    requirement: AiRequirement,
    providerConfigured: Boolean,
): AiFeatureStatus = when {
    !implemented -> AiFeatureStatus.IN_DEVELOPMENT
    requirement == AiRequirement.CLOUD_API && !providerConfigured -> AiFeatureStatus.REQUIRES_API
    else -> AiFeatureStatus.AVAILABLE
}
