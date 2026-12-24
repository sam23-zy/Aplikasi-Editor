package com.frameflow.studio.feature.aistudio

import androidx.annotation.StringRes
import com.frameflow.studio.core.designsystem.icon.FfIcon
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.model.ai.AiCategory
import com.frameflow.studio.core.model.ai.AiFeatureId
import com.frameflow.studio.core.model.ai.AiFeatureStatus
import com.frameflow.studio.core.model.ai.AiPlace

@get:StringRes
internal val AiFeatureId.title: Int
    get() = when (this) {
        AiFeatureId.AUTO_EDIT -> R.string.ai_feature_auto_edit
        AiFeatureId.SCENE_DETECTION -> R.string.ai_feature_scene_detection
        AiFeatureId.SMART_CROP -> R.string.ai_feature_smart_crop
        AiFeatureId.CAPTIONS -> R.string.ai_feature_captions
        AiFeatureId.BACKGROUND_REMOVER -> R.string.ai_feature_background_remover
        AiFeatureId.BACKGROUND_REPLACEMENT -> R.string.ai_feature_background_replacement
        AiFeatureId.IMAGE_ENHANCEMENT -> R.string.ai_feature_image_enhancement
        AiFeatureId.UPSCALING -> R.string.ai_feature_upscaling
        AiFeatureId.OBJECT_REMOVAL -> R.string.ai_feature_object_removal
        AiFeatureId.PORTRAIT_ENHANCEMENT -> R.string.ai_feature_portrait_enhancement
        AiFeatureId.SPEECH_TO_TEXT -> R.string.ai_feature_speech_to_text
        AiFeatureId.VOICEOVER -> R.string.ai_feature_voiceover
        AiFeatureId.MUSIC_GENERATION -> R.string.ai_feature_music_generation
        AiFeatureId.IMAGE_GENERATION -> R.string.ai_feature_image_generation
        AiFeatureId.PHOTO_TO_VIDEO -> R.string.ai_feature_photo_to_video
        AiFeatureId.VIDEO_GENERATION -> R.string.ai_feature_video_generation
    }

@get:StringRes
internal val AiFeatureId.description: Int
    get() = when (this) {
        AiFeatureId.AUTO_EDIT -> R.string.ai_feature_auto_edit_description
        AiFeatureId.SCENE_DETECTION -> R.string.ai_feature_scene_detection_description
        AiFeatureId.SMART_CROP -> R.string.ai_feature_smart_crop_description
        AiFeatureId.CAPTIONS -> R.string.ai_feature_captions_description
        AiFeatureId.BACKGROUND_REMOVER -> R.string.ai_feature_background_remover_description
        AiFeatureId.BACKGROUND_REPLACEMENT -> R.string.ai_feature_background_replacement_description
        AiFeatureId.IMAGE_ENHANCEMENT -> R.string.ai_feature_image_enhancement_description
        AiFeatureId.UPSCALING -> R.string.ai_feature_upscaling_description
        AiFeatureId.OBJECT_REMOVAL -> R.string.ai_feature_object_removal_description
        AiFeatureId.PORTRAIT_ENHANCEMENT -> R.string.ai_feature_portrait_enhancement_description
        AiFeatureId.SPEECH_TO_TEXT -> R.string.ai_feature_speech_to_text_description
        AiFeatureId.VOICEOVER -> R.string.ai_feature_voiceover_description
        AiFeatureId.MUSIC_GENERATION -> R.string.ai_feature_music_generation_description
        AiFeatureId.IMAGE_GENERATION -> R.string.ai_feature_image_generation_description
        AiFeatureId.PHOTO_TO_VIDEO -> R.string.ai_feature_photo_to_video_description
        AiFeatureId.VIDEO_GENERATION -> R.string.ai_feature_video_generation_description
    }

internal val AiFeatureId.icon: FfIcon
    get() = when (this) {
        AiFeatureId.AUTO_EDIT -> FfIcons.AutoEdit
        AiFeatureId.SCENE_DETECTION -> FfIcons.SceneDetection
        AiFeatureId.SMART_CROP -> FfIcons.SmartCrop
        AiFeatureId.CAPTIONS -> FfIcons.Captions
        AiFeatureId.BACKGROUND_REMOVER -> FfIcons.BackgroundRemove
        AiFeatureId.BACKGROUND_REPLACEMENT -> FfIcons.BackgroundReplace
        AiFeatureId.IMAGE_ENHANCEMENT -> FfIcons.Enhance
        AiFeatureId.UPSCALING -> FfIcons.Upscale
        AiFeatureId.OBJECT_REMOVAL -> FfIcons.ObjectRemove
        AiFeatureId.PORTRAIT_ENHANCEMENT -> FfIcons.Portrait
        AiFeatureId.SPEECH_TO_TEXT -> FfIcons.SpeechToText
        AiFeatureId.VOICEOVER -> FfIcons.Voiceover
        AiFeatureId.MUSIC_GENERATION -> FfIcons.MusicGeneration
        AiFeatureId.IMAGE_GENERATION -> FfIcons.ImageGeneration
        AiFeatureId.PHOTO_TO_VIDEO -> FfIcons.PhotoToVideo
        AiFeatureId.VIDEO_GENERATION -> FfIcons.VideoGeneration
    }

@get:StringRes
internal val AiCategory.title: Int
    get() = when (this) {
        AiCategory.VIDEO -> R.string.ai_category_video
        AiCategory.PHOTO -> R.string.ai_category_photo
        AiCategory.AUDIO_SPEECH -> R.string.ai_category_audio_speech
        AiCategory.GENERATIVE -> R.string.ai_category_generative
    }

/** The status on its own, as the filters and the legend name it. */
@get:StringRes
internal val AiFeatureStatus.label: Int
    get() = when (this) {
        AiFeatureStatus.AVAILABLE -> R.string.ai_status_available
        AiFeatureStatus.IN_DEVELOPMENT -> R.string.ai_status_in_development
        AiFeatureStatus.REQUIRES_API -> R.string.ai_status_requires_api
        AiFeatureStatus.NOT_ON_THIS_PHONE -> R.string.ai_status_not_on_this_phone
    }

@get:StringRes
internal val AiFeatureStatus.meaning: Int
    get() = when (this) {
        AiFeatureStatus.AVAILABLE -> R.string.ai_legend_available
        AiFeatureStatus.IN_DEVELOPMENT -> R.string.ai_legend_in_development
        AiFeatureStatus.REQUIRES_API -> R.string.ai_legend_requires_api
        AiFeatureStatus.NOT_ON_THIS_PHONE -> R.string.ai_legend_not_on_this_phone
    }

@get:StringRes
internal val AiFeatureStatus.emptyTitle: Int
    get() = when (this) {
        AiFeatureStatus.AVAILABLE -> R.string.ai_empty_available_title
        AiFeatureStatus.IN_DEVELOPMENT -> R.string.ai_empty_in_development_title
        AiFeatureStatus.REQUIRES_API -> R.string.ai_empty_requires_api_title
        AiFeatureStatus.NOT_ON_THIS_PHONE -> R.string.ai_empty_not_on_this_phone_title
    }

@get:StringRes
internal val AiFeatureStatus.emptyMessage: Int
    get() = when (this) {
        AiFeatureStatus.AVAILABLE -> R.string.ai_empty_available_message
        AiFeatureStatus.IN_DEVELOPMENT -> R.string.ai_empty_in_development_message
        AiFeatureStatus.REQUIRES_API -> R.string.ai_empty_requires_api_message
        AiFeatureStatus.NOT_ON_THIS_PHONE -> R.string.ai_empty_not_on_this_phone_message
    }

/** Where a feature runs, as the line under its description says it. */
@get:StringRes
internal val AiPlace.label: Int
    get() = when (this) {
        AiPlace.ON_DEVICE -> R.string.ai_place_on_device
        AiPlace.CLOUD -> R.string.ai_place_cloud
        AiPlace.BOTH -> R.string.ai_place_both
    }
