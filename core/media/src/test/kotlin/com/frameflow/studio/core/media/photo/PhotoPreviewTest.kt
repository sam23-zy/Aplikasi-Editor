package com.frameflow.studio.core.media.photo

import android.graphics.Rect
import android.graphics.RectF
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PhotoPreviewTest {
    @Test
    fun aFittedFrameLiesBetweenItsBars() {
        // The surface shows half the frame's height again above and below it.
        assertEquals(Rect(0, 100, 400, 300), frameOnSurface(RectF(0f, -0.5f, 1f, 1.5f), 400, 400))
    }

    @Test
    fun aZoomedFrameFillsTheSurface() {
        assertEquals(Rect(0, 0, 400, 300), frameOnSurface(RectF(0.25f, 0.25f, 0.75f, 0.75f), 400, 300))
    }

    @Test
    fun aFramePartlyOffTheSurfaceIsCut() {
        assertEquals(Rect(200, 0, 400, 300), frameOnSurface(RectF(-1f, 0f, 1f, 1f), 400, 300))
    }

    @Test
    fun aFrameOffTheSurfaceIsNotDrawn() {
        assertNull(frameOnSurface(RectF(1.5f, 0f, 2.5f, 1f), 400, 300))
        assertNull(frameOnSurface(RectF(0f, 0f, 0f, 1f), 400, 300))
    }
}
