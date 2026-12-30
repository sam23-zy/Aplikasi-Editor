package com.frameflow.studio.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import com.frameflow.studio.BuildConfig
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectFilter
import com.frameflow.studio.core.model.ai.AiFeatureId
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.feature.aistudio.navigation.AiStudioRoute
import com.frameflow.studio.feature.aistudio.navigation.ImageGenerationRoute
import com.frameflow.studio.feature.aistudio.navigation.MusicGenerationRoute
import com.frameflow.studio.feature.aistudio.navigation.SpeechToTextRoute
import com.frameflow.studio.feature.aistudio.navigation.VideoGenerationRoute
import com.frameflow.studio.feature.aistudio.navigation.aiStudioScreen
import com.frameflow.studio.feature.aistudio.navigation.imageGenerationScreen
import com.frameflow.studio.feature.aistudio.navigation.musicGenerationScreen
import com.frameflow.studio.feature.aistudio.navigation.navigateToImageGeneration
import com.frameflow.studio.feature.aistudio.navigation.navigateToMusicGeneration
import com.frameflow.studio.feature.aistudio.navigation.navigateToSpeechToText
import com.frameflow.studio.feature.aistudio.navigation.navigateToVideoGeneration
import com.frameflow.studio.feature.aistudio.navigation.navigateToVoiceover
import com.frameflow.studio.feature.aistudio.navigation.speechToTextScreen
import com.frameflow.studio.feature.aistudio.navigation.videoGenerationScreen
import com.frameflow.studio.feature.aistudio.navigation.voiceoverScreen
import com.frameflow.studio.feature.autoedit.navigation.AUTO_EDIT_MUSIC_RESULT
import com.frameflow.studio.feature.autoedit.navigation.AutoEditRoute
import com.frameflow.studio.feature.autoedit.navigation.AutoEditStartRoute
import com.frameflow.studio.feature.autoedit.navigation.autoEditScreen
import com.frameflow.studio.feature.autoedit.navigation.autoEditStartDialog
import com.frameflow.studio.feature.autoedit.navigation.navigateToAutoEditStart
import com.frameflow.studio.feature.autoedit.navigation.TemplateResultRoute
import com.frameflow.studio.feature.autoedit.navigation.templateResultScreen
import com.frameflow.studio.feature.autoedit.navigation.templateScreen
import com.frameflow.studio.feature.editor.navigation.AUDIO_PICK_RESULT
import com.frameflow.studio.feature.editor.navigation.EditorRoute
import com.frameflow.studio.feature.editor.navigation.EditorStartTool
import com.frameflow.studio.feature.editor.navigation.IMPORT_SKIPPED_RESULT
import com.frameflow.studio.feature.editor.navigation.editorScreen
import com.frameflow.studio.feature.editor.navigation.navigateToEditor
import com.frameflow.studio.feature.export.navigation.compressScreen
import com.frameflow.studio.feature.export.navigation.exportScreen
import com.frameflow.studio.feature.export.navigation.navigateToExport
import com.frameflow.studio.feature.gallery.GalleryMode
import com.frameflow.studio.feature.gallery.navigation.GalleryRoute
import com.frameflow.studio.feature.gallery.navigation.MusicRoute
import com.frameflow.studio.feature.gallery.navigation.galleryScreen
import com.frameflow.studio.feature.gallery.navigation.musicScreen
import com.frameflow.studio.feature.gallery.navigation.navigateToGallery
import com.frameflow.studio.feature.gallery.navigation.navigateToMusic
import com.frameflow.studio.feature.home.HomeQuickTool
import com.frameflow.studio.feature.home.navigation.HomeRoute
import com.frameflow.studio.feature.home.navigation.homeScreen
import com.frameflow.studio.feature.projects.navigation.ProjectsRoute
import com.frameflow.studio.feature.projects.navigation.navigateToTrash
import com.frameflow.studio.feature.projects.navigation.projectsScreen
import com.frameflow.studio.feature.projects.navigation.trashScreen
import com.frameflow.studio.feature.settings.AppInfo
import com.frameflow.studio.feature.settings.navigation.aboutScreen
import com.frameflow.studio.feature.settings.navigation.aiOnPhoneScreen
import com.frameflow.studio.feature.settings.navigation.aiProvidersScreen
import com.frameflow.studio.feature.settings.navigation.licencesScreen
import com.frameflow.studio.feature.settings.navigation.navigateToAbout
import com.frameflow.studio.feature.settings.navigation.navigateToAiOnPhone
import com.frameflow.studio.feature.settings.navigation.navigateToAiProviders
import com.frameflow.studio.feature.settings.navigation.navigateToLicences
import com.frameflow.studio.feature.settings.navigation.navigateToPrivacy
import com.frameflow.studio.feature.settings.navigation.navigateToStorage
import com.frameflow.studio.feature.settings.navigation.privacyScreen
import com.frameflow.studio.feature.settings.navigation.settingsScreen
import com.frameflow.studio.feature.settings.navigation.storageScreen
import com.frameflow.studio.feature.templates.navigation.templatesScreen

private const val TRANSITION_MS = 180

private val appInfo = AppInfo(
    versionName = BuildConfig.VERSION_NAME,
    versionCode = BuildConfig.VERSION_CODE.toLong(),
    buildType = BuildConfig.BUILD_TYPE,
    commit = BuildConfig.COMMIT,
)

@Composable
fun FrameflowNavHost(navController: NavHostController, modifier: Modifier = Modifier) {
    NavHost(
        navController = navController,
        startDestination = HomeRoute,
        modifier = modifier,
        enterTransition = { fadeIn(tween(TRANSITION_MS)) },
        exitTransition = { fadeOut(tween(TRANSITION_MS)) },
        popEnterTransition = { fadeIn(tween(TRANSITION_MS)) },
        popExitTransition = { fadeOut(tween(TRANSITION_MS)) },
    ) {
        homeScreen(
            onNewVideo = { navController.navigateToGallery(GalleryMode.NEW_VIDEO_PROJECT) },
            onNewPhoto = { navController.navigateToGallery(GalleryMode.NEW_PHOTO_PROJECT) },
            onOpenProject = { projectId, skipped -> navController.navigateToEditor(projectId, skipped) },
            onSeeAllProjects = { navController.navigateToProjects(ProjectFilter.ALL) },
            onOpenDrafts = { navController.navigateToProjects(ProjectFilter.DRAFTS) },
            onOpenTemplates = { navController.navigateToTopLevel(TopLevelDestination.TEMPLATES) },
            onOpenAiStudio = { navController.navigateToTopLevel(TopLevelDestination.AI_STUDIO) },
            onQuickTool = { tool -> navController.openQuickTool(tool) },
        )
        projectsScreen(
            onOpenProject = { projectId -> navController.navigateToEditor(projectId) },
            onNewVideo = { navController.navigateToGallery(GalleryMode.NEW_VIDEO_PROJECT) },
            onOpenTrash = { navController.navigateToTrash() },
        )
        trashScreen(onBack = { navController.popBackStack() })
        aiStudioScreen(
            opens = aiFeaturesThatOpen,
            onOpenFeature = { feature -> navController.openAiFeature(feature) },
            // Auto Edit's gate decides where its key is added; the others open AI providers.
            onOpenAiProviders = { feature ->
                if (feature == AiFeatureId.AUTO_EDIT) navController.openAutoEditStartFromAiStudio() else navController.openAiProvidersFromAiStudio()
            },
        )
        templatesScreen(onOpenTemplate = { templateId -> navController.openTemplate(templateId) })
        templateScreen(
            onBack = { navController.popBackStack() },
            onUseTemplate = { templateId, slots -> navController.openTemplateGallery(templateId, slots) },
        )
        templateResultScreen(
            onBack = { navController.popBackStack() },
            onReplaceSlot = { slot -> navController.openSlotGallery(slot) },
            onPickMusic = { navController.pickMusicForAutoEdit() },
            // Saved: the result and its gallery leave, so Back from the editor returns to the template.
            onOpenEditor = { projectId -> navController.openGeneratedProject(projectId, export = false) },
            onOpenExport = { projectId -> navController.openGeneratedProject(projectId, export = true) },
        )
        settingsScreen(
            appInfo = appInfo,
            onOpenAiOnPhone = { navController.navigateToAiOnPhone() },
            onOpenAiProviders = { navController.navigateToAiProviders() },
            onOpenStorage = { navController.navigateToStorage() },
            onOpenPrivacy = { navController.navigateToPrivacy() },
            onOpenAbout = { navController.navigateToAbout() },
        )
        aiOnPhoneScreen(onBack = { navController.popBackStack() })
        aiProvidersScreen(onBack = { navController.popBackStack() })
        storageScreen(onBack = { navController.popBackStack() })
        privacyScreen(onBack = { navController.popBackStack() })
        aboutScreen(
            appInfo = appInfo,
            onBack = { navController.popBackStack() },
            onOpenLicences = { navController.navigateToLicences() },
        )
        licencesScreen(onBack = { navController.popBackStack() })
        galleryScreen(
            onClose = { navController.popBackStack() },
            onOpenEditor = { projectId, skipped, mode ->
                // Back from the new project goes where the gallery was opened from, not to the gallery.
                navController.navigateToEditor(projectId, skipped, startToolFor(mode)) { popUpTo<GalleryRoute> { inclusive = true } }
            },
            onFinished = { skipped ->
                navController.previousBackStackEntry?.savedStateHandle?.set(IMPORT_SKIPPED_RESULT, skipped)
                navController.popBackStack()
            },
            onPicked = { route, uris, dates -> navController.deliverGalleryPick(route, uris, dates) },
        )
        autoEditStartDialog(
            onPick = { navController.openAutoEditGallery() },
            onConnectGemini = { navController.openAiProvidersForAutoEdit() },
            onClose = { navController.closeAutoEditStart() },
        )
        autoEditScreen(
            onBack = { navController.popBackStack() },
            // Saved: Auto Edit and its gallery leave, so Back from the editor goes where Auto Edit began,
            // and Back from export lands in the editor, on the new project.
            onOpenEditor = { projectId -> navController.openGeneratedProject(projectId, export = false) },
            onOpenExport = { projectId -> navController.openGeneratedProject(projectId, export = true) },
            onPickMusic = { navController.pickMusicForAutoEdit() },
            onOpenAiProviders = { navController.openAiProvidersFromAutoEdit() },
        )
        speechToTextScreen(
            onBack = { navController.popBackStack() },
            onOpenAiProviders = { navController.openAiProvidersFromSpeechToText() },
        )
        voiceoverScreen(onBack = { navController.popBackStack() })
        imageGenerationScreen(
            onBack = { navController.popBackStack() },
            onOpenProject = { projectId -> navController.navigateToEditor(projectId) },
            onOpenAiProviders = { navController.openAiProvidersFromImageGeneration() },
        )
        musicGenerationScreen(
            onBack = { navController.popBackStack() },
            onOpenAiProviders = { navController.openAiProvidersFromMusicGeneration() },
        )
        videoGenerationScreen(
            onBack = { navController.popBackStack() },
            onOpenProject = { projectId -> navController.navigateToEditor(projectId) },
            onOpenAiProviders = { navController.openAiProvidersFromVideoGeneration() },
        )
        musicScreen(
            onClose = { navController.popBackStack() },
            onPicked = { uri, name, relinkAssetId, handBack ->
                navController.deliverMusicPick(uri, name, relinkAssetId, handBack)
            },
        )
        editorScreen(
            onBack = { navController.popBackStack() },
            onAddMedia = { projectId -> navController.navigateToGallery(GalleryMode.ADD_TO_PROJECT, projectId) },
            onRelink = { projectId, assetId, kind ->
                val mode = if (kind == MediaKind.IMAGE) GalleryMode.RELINK_IMAGE else GalleryMode.RELINK_VIDEO
                navController.navigateToGallery(mode, projectId, assetId)
            },
            onAddLayers = { projectId -> navController.navigateToGallery(GalleryMode.ADD_LAYERS, projectId) },
            onExport = { projectId -> navController.navigateToExport(projectId) },
            onPickMusic = { projectId, relinkAssetId -> navController.navigateToMusic(projectId, relinkAssetId) },
            onAddOverlay = { projectId, atUs -> navController.navigateToGallery(GalleryMode.ADD_OVERLAY, projectId, atUs = atUs) },
            onReplaceClip = { projectId, clipId -> navController.replaceClipFromEditor(projectId, clipId) },
            onPickCutoutPhoto = { projectId -> navController.pickCutoutPhotoFromEditor(projectId) },
            onOpenAiProviders = { navController.openAiProvidersFromEditor() },
        )
        exportScreen(onBack = { navController.popBackStack() })
        compressScreen(onBack = { navController.popBackStack() })
    }
}

/** The gallery a Home quick tool picks its one video in. */
internal fun galleryModeFor(tool: HomeQuickTool): GalleryMode = when (tool) {
    HomeQuickTool.TRIM -> GalleryMode.QUICK_TRIM
    HomeQuickTool.SPEED -> GalleryMode.QUICK_SPEED
    HomeQuickTool.COMPRESS -> GalleryMode.COMPRESS
    HomeQuickTool.AUTO_EDIT -> GalleryMode.AUTO_EDIT
}

/** The gallery an AI Studio feature is used from, or null for one a tap opens nothing for. */
internal fun galleryModeFor(feature: AiFeatureId): GalleryMode? = when (feature) {
    AiFeatureId.AUTO_EDIT -> GalleryMode.AUTO_EDIT
    AiFeatureId.SCENE_DETECTION -> GalleryMode.QUICK_SCENES
    AiFeatureId.BACKGROUND_REMOVER, AiFeatureId.BACKGROUND_REPLACEMENT -> GalleryMode.QUICK_CUTOUT
    AiFeatureId.PORTRAIT_ENHANCEMENT -> GalleryMode.QUICK_RETOUCH
    AiFeatureId.OBJECT_REMOVAL -> GalleryMode.QUICK_ERASE
    AiFeatureId.UPSCALING -> GalleryMode.QUICK_UPSCALE
    AiFeatureId.IMAGE_ENHANCEMENT -> GalleryMode.QUICK_ENHANCE
    AiFeatureId.SMART_CROP -> GalleryMode.QUICK_REFRAME
    AiFeatureId.CAPTIONS -> GalleryMode.QUICK_CAPTIONS
    else -> null
}

/** The AI Studio features with a screen of their own, rather than a gallery first. */
private val aiFeaturesWithAScreen: Set<AiFeatureId> = setOf(
    AiFeatureId.SPEECH_TO_TEXT,
    AiFeatureId.VOICEOVER,
    AiFeatureId.IMAGE_GENERATION,
    AiFeatureId.MUSIC_GENERATION,
    AiFeatureId.PHOTO_TO_VIDEO,
    AiFeatureId.VIDEO_GENERATION,
)

/** The AI Studio features a tap opens. */
internal val aiFeaturesThatOpen: Set<AiFeatureId> =
    AiFeatureId.entries.filterTo(mutableSetOf()) { it in aiFeaturesWithAScreen || galleryModeFor(it) != null }

/**
 * Opens a Home quick tool, from Home only, so taps in a row open one: Auto Edit's gate, which
 * finds an AI before any gallery, or the tool's gallery.
 */
internal fun NavController.openQuickTool(tool: HomeQuickTool) {
    if (currentDestination?.hasRoute<HomeRoute>() != true) return
    if (tool == HomeQuickTool.AUTO_EDIT) navigateToAutoEditStart() else navigateToGallery(galleryModeFor(tool))
}

/**
 * Opens [feature]'s own screen, or its gallery, from AI Studio (Auto Edit's gate before its
 * gallery); a second tap, before AI Studio has gone, opens nothing more.
 */
internal fun NavController.openAiFeature(feature: AiFeatureId) {
    if (currentDestination?.hasRoute<AiStudioRoute>() != true) return
    when (feature) {
        AiFeatureId.AUTO_EDIT -> navigateToAutoEditStart()
        AiFeatureId.SPEECH_TO_TEXT -> navigateToSpeechToText()
        AiFeatureId.VOICEOVER -> navigateToVoiceover()
        AiFeatureId.IMAGE_GENERATION -> navigateToImageGeneration()
        AiFeatureId.MUSIC_GENERATION -> navigateToMusicGeneration()
        AiFeatureId.PHOTO_TO_VIDEO -> navigateToVideoGeneration(fromPhoto = true)
        AiFeatureId.VIDEO_GENERATION -> navigateToVideoGeneration(fromPhoto = false)
        else -> galleryModeFor(feature)?.let { navigateToGallery(it) }
    }
}

/** Opens Settings › AI providers for a feature that waits for a key, once however fast the taps come. */
internal fun NavController.openAiProvidersFromAiStudio() {
    if (currentDestination?.hasRoute<AiStudioRoute>() == true) navigateToAiProviders()
}

/** Opens Auto Edit's gate for its row that waits for a key, from AI Studio only, so taps in a row open one gate. */
internal fun NavController.openAutoEditStartFromAiStudio() {
    if (currentDestination?.hasRoute<AiStudioRoute>() == true) navigateToAutoEditStart()
}

/**
 * The gate's way on, with an AI to make the edit: Auto Edit's gallery in the gate's place, once,
 * so Back from the gallery returns where the gate was opened.
 */
internal fun NavController.openAutoEditGallery() {
    if (currentDestination?.hasRoute<AutoEditStartRoute>() != true) return
    navigateToGallery(GalleryMode.AUTO_EDIT) { popUpTo<AutoEditStartRoute> { inclusive = true } }
}

/** The gate's Connect Gemini: Settings › AI providers at Gemini, in the gate's place, once. */
internal fun NavController.openAiProvidersForAutoEdit() {
    if (currentDestination?.hasRoute<AutoEditStartRoute>() != true) return
    navigateToAiProviders(focus = AiProviderId.GEMINI) { popUpTo<AutoEditStartRoute> { inclusive = true } }
}

/** Leaves the gate; a second Close, or Close after a tap outside, leaves nothing more. */
internal fun NavController.closeAutoEditStart() {
    popBackStack<AutoEditStartRoute>(inclusive = true)
}

/** Opens Settings › AI providers to add a key, from the editor only, so taps in a row open one page. */
internal fun NavController.openAiProvidersFromEditor() {
    if (currentDestination?.hasRoute<EditorRoute>() == true) navigateToAiProviders()
}

/** Opens Settings › AI providers at Gemini, from Auto Edit only, so taps in a row open one page. */
internal fun NavController.openAiProvidersFromAutoEdit() {
    if (currentDestination?.hasRoute<AutoEditRoute>() == true) navigateToAiProviders(focus = AiProviderId.GEMINI)
}

/** Opens Settings › AI providers for a Groq key, from Speech to text only, so taps in a row open one page. */
internal fun NavController.openAiProvidersFromSpeechToText() {
    if (currentDestination?.hasRoute<SpeechToTextRoute>() == true) navigateToAiProviders()
}

/** Opens Settings › AI providers for a Stability AI key, from Image generation only, so taps in a row open one page. */
internal fun NavController.openAiProvidersFromImageGeneration() {
    if (currentDestination?.hasRoute<ImageGenerationRoute>() == true) navigateToAiProviders()
}

/** Opens Settings › AI providers for a Stability AI key, from Music generation only, so taps in a row open one page. */
internal fun NavController.openAiProvidersFromMusicGeneration() {
    if (currentDestination?.hasRoute<MusicGenerationRoute>() == true) navigateToAiProviders()
}

/** Opens Settings › AI providers for a Gemini API key, from Photo to video or Video generation only, so taps in a row open one page. */
internal fun NavController.openAiProvidersFromVideoGeneration() {
    if (currentDestination?.hasRoute<VideoGenerationRoute>() == true) navigateToAiProviders()
}

/**
 * Opens the gallery for one photo or video to put in place of main clip [clipId]'s media, once: a
 * second tap on Replace, before the editor has gone, opens no second gallery.
 */
internal fun NavController.replaceClipFromEditor(projectId: String, clipId: String) {
    if (currentDestination?.hasRoute<EditorRoute>() == true) {
        navigateToGallery(GalleryMode.REPLACE_CLIP, projectId = projectId, clipId = clipId)
    }
}

/** Opens the gallery for a photo to go behind the cut-out subject, from the editor only. */
internal fun NavController.pickCutoutPhotoFromEditor(projectId: String) {
    if (currentDestination?.hasRoute<EditorRoute>() == true) {
        navigateToGallery(GalleryMode.CUTOUT_BACKGROUND, projectId = projectId)
    }
}

/** How the editor opens a project the gallery made in [mode]: ready for the quick tool, or as usual. */
internal fun startToolFor(mode: GalleryMode): EditorStartTool? = when (mode) {
    GalleryMode.QUICK_TRIM -> EditorStartTool.TRIM
    GalleryMode.QUICK_SPEED -> EditorStartTool.SPEED
    GalleryMode.QUICK_SCENES -> EditorStartTool.SCENES
    GalleryMode.QUICK_CUTOUT -> EditorStartTool.CUT_OUT
    GalleryMode.QUICK_RETOUCH -> EditorStartTool.RETOUCH
    GalleryMode.QUICK_ERASE -> EditorStartTool.ERASE
    GalleryMode.QUICK_UPSCALE -> EditorStartTool.UPSCALE
    GalleryMode.QUICK_ENHANCE -> EditorStartTool.ENHANCE
    GalleryMode.QUICK_REFRAME -> EditorStartTool.SMART_CROP
    GalleryMode.QUICK_CAPTIONS -> EditorStartTool.CAPTIONS
    else -> null
}

/**
 * Opens the Projects tab on [filter], as a fresh list: the tab's last search and scroll give
 * way to what was asked for.
 */
fun NavController.navigateToProjects(filter: ProjectFilter) {
    navigate(ProjectsRoute(filter)) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
    }
}

/** Switches tabs: one entry per tab on the back stack, each tab keeping its own state. */
fun NavController.navigateToTopLevel(destination: TopLevelDestination) {
    navigate(destination.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/**
 * Opens the music picker over Auto Edit or a template's result, to hand its song back, once: a
 * second tap as its sheet closes opens no second picker.
 */
internal fun NavController.pickMusicForAutoEdit() {
    val here = currentDestination ?: return
    if (here.hasRoute<AutoEditRoute>() || here.hasRoute<TemplateResultRoute>()) navigateToMusic()
}

/**
 * Hands the music picker's pick to the screen below it and closes the picker: Auto Edit takes the
 * song and its name, the editor the sound and the asset it relinks. Only once: a second pick as the
 * picker leaves would otherwise close the screen below it.
 */
internal fun NavController.deliverMusicPick(uri: String, name: String, relinkAssetId: String?, handBack: Boolean) {
    if (currentDestination?.hasRoute<MusicRoute>() != true) return
    val results = previousBackStackEntry?.savedStateHandle
    if (handBack) {
        results?.set(AUTO_EDIT_MUSIC_RESULT, arrayListOf(uri, name))
    } else {
        results?.set(AUDIO_PICK_RESULT, arrayListOf(uri, relinkAssetId.orEmpty()))
    }
    popBackStack()
}
