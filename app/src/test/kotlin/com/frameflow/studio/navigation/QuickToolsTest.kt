package com.frameflow.studio.navigation

import com.frameflow.studio.core.data.ai.AiCatalogRepository
import com.frameflow.studio.core.model.ai.AiFeatureId
import com.frameflow.studio.core.model.ai.AiFeatureStatus
import com.frameflow.studio.core.testing.FakeAiEngines
import com.frameflow.studio.core.testing.testKeyVault
import com.frameflow.studio.feature.editor.navigation.EditorStartTool
import com.frameflow.studio.feature.gallery.GalleryMode
import com.frameflow.studio.feature.home.HomeQuickTool
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

class QuickToolsTest {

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
