package com.frameflow.studio.navigation

import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.dialog
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ai.AiFeatureId
import com.frameflow.studio.feature.aistudio.navigation.AiStudioRoute
import com.frameflow.studio.feature.aistudio.navigation.ImageGenerationRoute
import com.frameflow.studio.feature.aistudio.navigation.MusicGenerationRoute
import com.frameflow.studio.feature.aistudio.navigation.SpeechToTextRoute
import com.frameflow.studio.feature.aistudio.navigation.VideoGenerationRoute
import com.frameflow.studio.feature.aistudio.navigation.VoiceoverRoute
import com.frameflow.studio.feature.autoedit.navigation.AutoEditRoute
import com.frameflow.studio.feature.autoedit.navigation.AutoEditStartRoute
import com.frameflow.studio.feature.editor.navigation.EditorRoute
import com.frameflow.studio.feature.editor.navigation.EditorStartTool
import com.frameflow.studio.feature.gallery.GalleryMode
import com.frameflow.studio.feature.gallery.navigation.GalleryRoute
import com.frameflow.studio.feature.settings.navigation.AiProvidersRoute
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A tap on an AI Studio feature opens its gallery or its screen, once however fast the taps come. */
@RunWith(AndroidJUnit4::class)
class AiFeatureOpeningTest {

    @get:Rule
    val compose = createComposeRule()

    private lateinit var nav: NavHostController

    private fun showAiStudio() {
        compose.setContent {
            nav = rememberNavController()
            NavHost(nav, startDestination = AiStudioRoute) {
                composable<AiStudioRoute> { Text("ai studio") }
                composable<GalleryRoute> { Text("gallery") }
                composable<SpeechToTextRoute> { Text("speech to text") }
                composable<VoiceoverRoute> { Text("voiceover") }
                composable<ImageGenerationRoute> { Text("image") }
                composable<MusicGenerationRoute> { Text("music") }
                composable<VideoGenerationRoute> { Text("video") }
                composable<AiProvidersRoute> { Text("ai providers") }
                composable<EditorRoute> { Text("editor") }
                composable<AutoEditRoute> { Text("auto edit") }
                dialog<AutoEditStartRoute> { Text("gate") }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun sceneDetectionOpensOneGalleryHowEverOftenItIsTapped() {
        showAiStudio()

        compose.runOnIdle {
            nav.openAiFeature(AiFeatureId.SCENE_DETECTION)
            nav.openAiFeature(AiFeatureId.SCENE_DETECTION)
        }

        compose.runOnIdle {
            assertEquals(GalleryMode.QUICK_SCENES, nav.currentBackStackEntry!!.toRoute<GalleryRoute>().mode)
            nav.popBackStack()
            assertTrue(nav.currentDestination!!.hasRoute<AiStudioRoute>(), "one gallery, so one Back returns to AI Studio")
        }
    }

    @Test
    fun autoEditOpensTheGate() {
        showAiStudio()

        compose.runOnIdle {
            nav.openAiFeature(AiFeatureId.AUTO_EDIT)
            nav.openAiFeature(AiFeatureId.AUTO_EDIT)
        }

        compose.runOnIdle {
            assertTrue(nav.currentDestination!!.hasRoute<AutoEditStartRoute>(), "the gate decides before any gallery")
            nav.popBackStack()
            assertTrue(nav.currentDestination!!.hasRoute<AiStudioRoute>(), "one gate, so one Back returns to AI Studio")
        }
    }

    @Test
    fun autoEditWaitingForAKeyOpensTheGateToo() {
        showAiStudio()

        compose.runOnIdle {
            nav.openAutoEditStartFromAiStudio()
            nav.openAutoEditStartFromAiStudio()
        }

        compose.runOnIdle {
            assertTrue(nav.currentDestination!!.hasRoute<AutoEditStartRoute>())
            nav.popBackStack()
            assertTrue(nav.currentDestination!!.hasRoute<AiStudioRoute>(), "one gate, so one Back returns to AI Studio")
        }
    }

    @Test
    fun theGateGoesOnToTheGalleryInItsPlace() {
        showAiStudio()
        compose.runOnIdle { nav.openAiFeature(AiFeatureId.AUTO_EDIT) }

        compose.runOnIdle {
            nav.openAutoEditGallery()
            nav.openAutoEditGallery()
        }

        compose.runOnIdle {
            assertEquals(GalleryMode.AUTO_EDIT, nav.currentBackStackEntry!!.toRoute<GalleryRoute>().mode)
            assertTrue(nav.previousBackStackEntry!!.destination.hasRoute<AiStudioRoute>(), "the gate is gone, and one gallery opened")
            nav.popBackStack()
            assertTrue(nav.currentDestination!!.hasRoute<AiStudioRoute>(), "Back from the gallery returns to AI Studio")
        }
    }

    @Test
    fun connectGeminiOpensAiProvidersAtGemini() {
        showAiStudio()
        compose.runOnIdle { nav.openAiFeature(AiFeatureId.AUTO_EDIT) }

        compose.runOnIdle {
            nav.openAiProvidersForAutoEdit()
            nav.openAiProvidersForAutoEdit()
        }

        compose.runOnIdle {
            assertEquals(AiProvidersRoute(focus = "GEMINI"), nav.currentBackStackEntry!!.toRoute<AiProvidersRoute>())
            assertTrue(nav.previousBackStackEntry!!.destination.hasRoute<AiStudioRoute>(), "the gate is gone, and one page opened")
            nav.popBackStack()
            assertTrue(nav.currentDestination!!.hasRoute<AiStudioRoute>())
        }
    }

    @Test
    fun closingTheGateTwiceLeavesOnlyIt() {
        showAiStudio()
        compose.runOnIdle { nav.openAiFeature(AiFeatureId.AUTO_EDIT) }

        // Close, then Close again or a tap outside, before the gate has gone.
        compose.runOnIdle {
            nav.closeAutoEditStart()
            nav.closeAutoEditStart()
        }

        compose.runOnIdle { assertTrue(nav.currentDestination?.hasRoute<AiStudioRoute>() == true, "AI Studio stays open under the gate") }
    }

    @Test
    fun backgroundToolsOpenTheGalleryForOnePhoto() {
        showAiStudio()
        for (feature in listOf(AiFeatureId.BACKGROUND_REMOVER, AiFeatureId.BACKGROUND_REPLACEMENT)) {
            compose.runOnIdle { nav.openAiFeature(feature) }

            compose.runOnIdle {
                val route = nav.currentBackStackEntry!!.toRoute<GalleryRoute>()
                assertEquals(GalleryMode.QUICK_CUTOUT, route.mode, "$feature")
                assertEquals(1, route.maxSelection)
                assertEquals(setOf(MediaKind.IMAGE), route.mode.kinds)
                nav.popBackStack()
            }
        }
    }

    @Test
    fun quickCutoutOpensCutOut() {
        assertEquals(EditorStartTool.CUT_OUT, startToolFor(GalleryMode.QUICK_CUTOUT))
        assertNull(startToolFor(GalleryMode.CUTOUT_BACKGROUND))
    }

    @Test
    fun portraitEnhancementOpensRetouch() {
        showAiStudio()

        compose.runOnIdle { nav.openAiFeature(AiFeatureId.PORTRAIT_ENHANCEMENT) }

        compose.runOnIdle {
            val route = nav.currentBackStackEntry!!.toRoute<GalleryRoute>()
            assertEquals(GalleryMode.QUICK_RETOUCH, route.mode)
            assertEquals(1, route.maxSelection)
            assertEquals(setOf(MediaKind.IMAGE), route.mode.kinds)
        }
        assertEquals(EditorStartTool.RETOUCH, startToolFor(GalleryMode.QUICK_RETOUCH))
    }

    @Test
    fun objectRemovalOpensOnePhotoThenErase() {
        showAiStudio()

        compose.runOnIdle { nav.openAiFeature(AiFeatureId.OBJECT_REMOVAL) }

        compose.runOnIdle {
            val route = nav.currentBackStackEntry!!.toRoute<GalleryRoute>()
            assertEquals(GalleryMode.QUICK_ERASE, route.mode)
            assertEquals(1, route.maxSelection)
            assertEquals(setOf(MediaKind.IMAGE), route.mode.kinds)
        }
        assertEquals(EditorStartTool.ERASE, startToolFor(GalleryMode.QUICK_ERASE))
    }

    @Test
    fun upscalingOpensOnePhotoThenUpscale() {
        showAiStudio()

        compose.runOnIdle { nav.openAiFeature(AiFeatureId.UPSCALING) }

        compose.runOnIdle {
            val route = nav.currentBackStackEntry!!.toRoute<GalleryRoute>()
            assertEquals(GalleryMode.QUICK_UPSCALE, route.mode)
            assertEquals(1, route.maxSelection)
            assertEquals(setOf(MediaKind.IMAGE), route.mode.kinds)
        }
        assertEquals(EditorStartTool.UPSCALE, startToolFor(GalleryMode.QUICK_UPSCALE))
    }

    @Test
    fun enhancementOpensOnePhotoThenEnhance() {
        showAiStudio()

        compose.runOnIdle { nav.openAiFeature(AiFeatureId.IMAGE_ENHANCEMENT) }

        compose.runOnIdle {
            val route = nav.currentBackStackEntry!!.toRoute<GalleryRoute>()
            assertEquals(GalleryMode.QUICK_ENHANCE, route.mode)
            assertEquals(1, route.maxSelection)
            assertEquals(setOf(MediaKind.IMAGE), route.mode.kinds)
        }
        assertEquals(EditorStartTool.ENHANCE, startToolFor(GalleryMode.QUICK_ENHANCE))
    }

    @Test
    fun smartCropOpensTheGalleryForOneVideo() {
        showAiStudio()

        compose.runOnIdle { nav.openAiFeature(AiFeatureId.SMART_CROP) }

        compose.runOnIdle {
            val route = nav.currentBackStackEntry!!.toRoute<GalleryRoute>()
            assertEquals(GalleryMode.QUICK_REFRAME, route.mode)
            assertEquals(1, route.maxSelection)
            assertEquals(setOf(MediaKind.VIDEO), route.mode.kinds)
        }
        assertEquals(EditorStartTool.SMART_CROP, startToolFor(GalleryMode.QUICK_REFRAME))
    }

    @Test
    fun speechToTextOpensItsScreen() {
        showAiStudio()

        compose.runOnIdle {
            nav.openAiFeature(AiFeatureId.SPEECH_TO_TEXT)
            nav.openAiFeature(AiFeatureId.SPEECH_TO_TEXT)
        }

        compose.runOnIdle {
            assertTrue(nav.currentDestination!!.hasRoute<SpeechToTextRoute>())
            nav.popBackStack()
            assertTrue(nav.currentDestination!!.hasRoute<AiStudioRoute>(), "one screen, so one Back returns to AI Studio")
        }
    }

    @Test
    fun voiceoverOpensItsScreen() {
        showAiStudio()

        compose.runOnIdle {
            nav.openAiFeature(AiFeatureId.VOICEOVER)
            nav.openAiFeature(AiFeatureId.VOICEOVER)
        }

        compose.runOnIdle {
            assertTrue(nav.currentDestination!!.hasRoute<VoiceoverRoute>())
            nav.popBackStack()
            assertTrue(nav.currentDestination!!.hasRoute<AiStudioRoute>(), "one screen, so one Back returns to AI Studio")
        }
    }

    @Test
    fun captionsOpensTheGalleryForOneVideo() {
        showAiStudio()

        compose.runOnIdle { nav.openAiFeature(AiFeatureId.CAPTIONS) }

        compose.runOnIdle {
            val route = nav.currentBackStackEntry!!.toRoute<GalleryRoute>()
            assertEquals(GalleryMode.QUICK_CAPTIONS, route.mode)
            assertEquals(1, route.maxSelection)
            assertEquals(setOf(MediaKind.VIDEO), route.mode.kinds)
        }
        assertEquals(EditorStartTool.CAPTIONS, startToolFor(GalleryMode.QUICK_CAPTIONS))
    }

    @Test
    fun requiresApiOpensSettingsAiProviders() {
        showAiStudio()

        compose.runOnIdle {
            nav.openAiProvidersFromAiStudio()
            nav.openAiProvidersFromAiStudio()
        }

        compose.runOnIdle {
            assertTrue(nav.currentDestination!!.hasRoute<AiProvidersRoute>())
            nav.popBackStack()
            assertTrue(nav.currentDestination!!.hasRoute<AiStudioRoute>(), "one AI providers page, however fast the taps come")
        }
    }

    @Test
    fun addKeyInTheEditorOpensOneAiProvidersPage() {
        showAiStudio()
        compose.runOnIdle { nav.navigate(EditorRoute("p1")) }

        compose.runOnIdle {
            nav.openAiProvidersFromEditor()
            nav.openAiProvidersFromEditor()
        }

        compose.runOnIdle {
            assertTrue(nav.currentDestination!!.hasRoute<AiProvidersRoute>())
            nav.popBackStack()
            assertTrue(nav.currentDestination!!.hasRoute<EditorRoute>(), "one AI providers page, so one Back returns to the editor")
        }
    }

    @Test
    fun connectGeminiInAutoEditOpensOneAiProvidersPage() {
        showAiStudio()
        compose.runOnIdle { nav.navigate(AutoEditRoute(listOf("content://media/external/video/media/1"), listOf(0L))) }

        compose.runOnIdle {
            nav.openAiProvidersFromAutoEdit()
            nav.openAiProvidersFromAutoEdit()
        }

        compose.runOnIdle {
            assertEquals("GEMINI", nav.currentBackStackEntry!!.toRoute<AiProvidersRoute>().focus, "at Gemini, whose key Auto Edit uses")
            nav.popBackStack()
            assertTrue(nav.currentDestination!!.hasRoute<AutoEditRoute>(), "one AI providers page, so one Back returns to Auto Edit")
        }
    }

    @Test
    fun addKeyInSpeechToTextOpensOneAiProvidersPage() {
        showAiStudio()
        compose.runOnIdle { nav.navigate(SpeechToTextRoute) }

        compose.runOnIdle {
            nav.openAiProvidersFromSpeechToText()
            nav.openAiProvidersFromSpeechToText()
        }

        compose.runOnIdle {
            assertTrue(nav.currentDestination!!.hasRoute<AiProvidersRoute>())
            nav.popBackStack()
            assertTrue(nav.currentDestination!!.hasRoute<SpeechToTextRoute>())
        }
    }

    @Test
    fun imageGenerationOpensItsScreen() {
        showAiStudio()
        assertTrue(AiFeatureId.IMAGE_GENERATION in aiFeaturesThatOpen)

        compose.runOnIdle {
            nav.openAiFeature(AiFeatureId.IMAGE_GENERATION)
            nav.openAiFeature(AiFeatureId.IMAGE_GENERATION)
        }

        compose.runOnIdle {
            assertTrue(nav.currentDestination!!.hasRoute<ImageGenerationRoute>())
            nav.popBackStack()
            assertTrue(nav.currentDestination!!.hasRoute<AiStudioRoute>(), "one screen, so one Back returns to AI Studio")
        }
    }

    @Test
    fun addKeyInImageGenerationOpensOneAiProvidersPage() {
        showAiStudio()
        compose.runOnIdle { nav.navigate(ImageGenerationRoute) }

        compose.runOnIdle {
            nav.openAiProvidersFromImageGeneration()
            nav.openAiProvidersFromImageGeneration()
        }

        compose.runOnIdle {
            assertTrue(nav.currentDestination!!.hasRoute<AiProvidersRoute>())
            nav.popBackStack()
            assertTrue(nav.currentDestination!!.hasRoute<ImageGenerationRoute>())
        }
    }

    @Test
    fun musicGenerationOpensItsScreen() {
        showAiStudio()
        assertTrue(AiFeatureId.MUSIC_GENERATION in aiFeaturesThatOpen)

        compose.runOnIdle {
            nav.openAiFeature(AiFeatureId.MUSIC_GENERATION)
            nav.openAiFeature(AiFeatureId.MUSIC_GENERATION)
        }

        compose.runOnIdle {
            assertTrue(nav.currentDestination!!.hasRoute<MusicGenerationRoute>())
            nav.popBackStack()
            assertTrue(nav.currentDestination!!.hasRoute<AiStudioRoute>(), "one screen, so one Back returns to AI Studio")
        }
    }

    @Test
    fun addKeyInMusicGenerationOpensOneAiProvidersPage() {
        showAiStudio()
        compose.runOnIdle { nav.navigate(MusicGenerationRoute) }

        compose.runOnIdle {
            nav.openAiProvidersFromMusicGeneration()
            nav.openAiProvidersFromMusicGeneration()
        }

        compose.runOnIdle {
            assertTrue(nav.currentDestination!!.hasRoute<AiProvidersRoute>())
            nav.popBackStack()
            assertTrue(nav.currentDestination!!.hasRoute<MusicGenerationRoute>())
        }
    }

    @Test
    fun photoToVideoAndVideoGenerationOpenTheVideoScreen() {
        showAiStudio()

        compose.runOnIdle {
            nav.openAiFeature(AiFeatureId.PHOTO_TO_VIDEO)
            nav.openAiFeature(AiFeatureId.PHOTO_TO_VIDEO)
        }

        compose.runOnIdle {
            assertTrue(nav.currentBackStackEntry!!.toRoute<VideoGenerationRoute>().fromPhoto)
            nav.popBackStack()
            assertTrue(nav.currentDestination!!.hasRoute<AiStudioRoute>(), "one screen, so one Back returns to AI Studio")
            nav.openAiFeature(AiFeatureId.VIDEO_GENERATION)
        }

        compose.runOnIdle {
            assertEquals(false, nav.currentBackStackEntry!!.toRoute<VideoGenerationRoute>().fromPhoto)
        }
    }

    @Test
    fun addKeyInVideoGenerationOpensOneAiProvidersPage() {
        showAiStudio()
        compose.runOnIdle { nav.navigate(VideoGenerationRoute(fromPhoto = true)) }

        compose.runOnIdle {
            nav.openAiProvidersFromVideoGeneration()
            nav.openAiProvidersFromVideoGeneration()
        }

        compose.runOnIdle {
            assertTrue(nav.currentDestination!!.hasRoute<AiProvidersRoute>())
            nav.popBackStack()
            assertTrue(nav.currentDestination!!.hasRoute<VideoGenerationRoute>())
        }
    }

    @Test
    fun everyFeatureOpens() {
        assertEquals(AiFeatureId.entries.toSet(), aiFeaturesThatOpen)
    }
}
