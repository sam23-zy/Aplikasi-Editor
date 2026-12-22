package com.frameflow.studio.core.media.thumbnail

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.request.Options
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VideoFrameFetcherTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun key_namesTheMediaTimeAndSize() {
        val request = VideoFrameRequest(uri = "content://v", timeUs = 1_000_000, widthPx = 96, heightPx = 54)

        assertEquals("frame:content://v@1000000:96x54", VideoFrameFetcher.Key().key(request, Options(context)))
    }

    @Test
    fun coverLongSide_coversTheTileWithoutScalingUp() {
        // 4:3 into a 16:9 tile: the width decides.
        assertEquals(96, MediaBitmaps.coverLongSide(320, 240, boxWidth = 96, boxHeight = 54))
        // An upright portrait video: still the width, so the long side is the height.
        assertEquals(171, MediaBitmaps.coverLongSide(1080, 1920, boxWidth = 96, boxHeight = 54))
        // Smaller than the tile: never enlarged.
        assertEquals(64, MediaBitmaps.coverLongSide(64, 48, boxWidth = 96, boxHeight = 54))
        // Unknown size: the tile's long side.
        assertEquals(96, MediaBitmaps.coverLongSide(0, 0, boxWidth = 96, boxHeight = 54))
    }
}
