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
import com.frameflow.studio.core.data.ai.AiCatalogRepository
import com.frameflow.studio.core.model.ai.AiFeatureId
import com.frameflow.studio.core.model.ai.AiFeatureStatus
import com.frameflow.studio.core.testing.FakeAiEngines
import com.frameflow.studio.core.testing.testKeyVault
import com.frameflow.studio.feature.autoedit.navigation.AutoEditStartRoute
import com.frameflow.studio.feature.editor.navigation.EditorStartTool
import com.frameflow.studio.feature.gallery.GalleryMode
import com.frameflow.studio.feature.gallery.navigation.GalleryRoute
import com.frameflow.studio.feature.home.HomeQuickTool
import com.frameflow.studio.feature.home.navigation.HomeRoute
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

@RunWith(AndroidJUnit4::class)
class QuickToolsTest {

    @get:Rule
    val compose = createComposeRule()

    private lateinit var nav: NavHostController

    private fun showHome() {
        compose.setContent {
            nav = rememberNavController()
            NavHost(nav, startDestination = HomeRoute) {
                composable<HomeRoute> { Text("home") }
                composable<GalleryRoute> { Text("gallery") }
                dialog<AutoEditStartRoute> { Text("gate") }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun autoEditFromHomeOpensTheGateFirst() {
        showHome()

        compose.runOnIdle { nav.openQuickTool(HomeQuickTool.AUTO_EDIT) }

        compose.runOnIdle {
            assertTrue(nav.currentDestination!!.hasRoute<AutoEditStartRoute>(), "the gate decides before any gallery")
            nav.popBackStack()
            nav.openQuickTool(HomeQuickTool.TRIM)
        }
        compose.runOnIdle { assertEquals(GalleryMode.QUICK_TRIM, nav.currentBackStackEntry!!.toRoute<GalleryRoute>().mode) }
    }

    @Test
    fun autoEditTappedTwiceOpensOneGate() {
        showHome()

        compose.runOnIdle {
            nav.openQuickTool(HomeQuickTool.AUTO_EDIT)
            nav.openQuickTool(HomeQuickTool.AUTO_EDIT)
        }

        compose.runOnIdle {
            assertTrue(nav.currentDestination!!.hasRoute<AutoEditStartRoute>())
            nav.popBackStack()
            assertTrue(nav.currentDestination!!.hasRoute<HomeRoute>(), "one gate, so one Back returns Home")
        }
    }

    @Test
    fun aQuickToolTappedTwiceOpensOneGallery() {
        showHome()

        compose.runOnIdle {
            nav.openQuickTool(HomeQuickTool.COMPRESS)
            nav.openQuickTool(HomeQuickTool.COMPRESS)
        }

        compose.runOnIdle {
            assertEquals(GalleryMode.COMPRESS, nav.currentBackStackEntry!!.toRoute<GalleryRoute>().mode)
            nav.popBackStack()
            assertTrue(nav.currentDestination!!.hasRoute<HomeRoute>(), "one gallery, so one Back returns Home")
        }
    }

    @Test
    fun eachQuickToolPicksInItsOwnGalleryMode() {
        assertEquals(GalleryMode.QUICK_TRIM, galleryModeFor(HomeQuickTool.TRIM))
        assertEquals(GalleryMode.QUICK_SPEED, galleryModeFor(HomeQuickTool.SPEED))
        assertEquals(GalleryMode.COMPRESS, galleryModeFor(HomeQuickTool.COMPRESS))
        assertEquals(GalleryMode.AUTO_EDIT, galleryModeFor(HomeQuickTool.AUTO_EDIT))
    }

    @Test
    fun eachAvailableAiFeatureOpensItsGallery() = runTest {
        assertEquals(GalleryMode.AUTO_EDIT, galleryModeFor(AiFeatureId.AUTO_EDIT))
        assertEquals(GalleryMode.QUICK_SCENES, galleryModeFor(AiFeatureId.SCENE_DETECTION))
        assertEquals(GalleryMode.QUICK_CAPTIONS, galleryModeFor(AiFeatureId.CAPTIONS))
        assertNull(galleryModeFor(AiFeatureId.IMAGE_GENERATION), "made in the cloud, which Part B adds")

        val available = AiCatalogRepository(FakeAiEngines(), testKeyVault()).features.first().filter { it.status == AiFeatureStatus.AVAILABLE }
        assertTrue(available.isNotEmpty())
        available.forEach { assertTrue(it.id in aiFeaturesThatOpen, "${it.id} is available, so it opens somewhere") }
        assertTrue(AiFeatureId.SPEECH_TO_TEXT in aiFeaturesThatOpen, "its own screen, not a gallery")
        assertTrue(AiFeatureId.VOICEOVER in aiFeaturesThatOpen, "its own screen, not a gallery")
    }

    @Test
    fun theNewProjectOpensWithTheMatchingTool() {
        assertEquals(EditorStartTool.TRIM, startToolFor(GalleryMode.QUICK_TRIM))
        assertEquals(EditorStartTool.SPEED, startToolFor(GalleryMode.QUICK_SPEED))
        assertEquals(EditorStartTool.SCENES, startToolFor(GalleryMode.QUICK_SCENES))
        assertNull(startToolFor(GalleryMode.NEW_VIDEO_PROJECT))
        assertNull(startToolFor(GalleryMode.NEW_PHOTO_PROJECT))
    }
}
