package com.frameflow.studio.navigation

import com.frameflow.studio.feature.editor.navigation.EditorStartTool
import com.frameflow.studio.feature.gallery.GalleryMode
import com.frameflow.studio.feature.home.HomeQuickTool
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class QuickToolsTest {

    @Test
    fun eachQuickToolPicksInItsOwnGalleryMode() {
        assertEquals(GalleryMode.QUICK_TRIM, galleryModeFor(HomeQuickTool.TRIM))
        assertEquals(GalleryMode.QUICK_SPEED, galleryModeFor(HomeQuickTool.SPEED))
        assertEquals(GalleryMode.COMPRESS, galleryModeFor(HomeQuickTool.COMPRESS))
        assertEquals(GalleryMode.AUTO_EDIT, galleryModeFor(HomeQuickTool.AUTO_EDIT))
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
