package com.frameflow.studio.core.media.preview

import androidx.media3.common.util.Size
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.Easing
import com.frameflow.studio.core.model.Keyframe
import com.frameflow.studio.core.model.LayerPlacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PreFitTest {

    @Test
    fun pictureLargerThanTheFrameShrinksToItsDrawnSize() {
        assertEquals(0.1875f, PreFit.scale(3840, 2160, 720, 1280, 1f)!!, 1e-4f)
    }

    @Test
    fun pictureNoLargerThanItsDrawnSizeIsLeftAlone() {
        assertNull(PreFit.scale(640, 360, 720, 1280, 1f))
    }

    @Test
    fun zoomedLargeClipKeepsThePixelsItsZoomNeeds() {
        assertEquals(0.75f, PreFit.scale(3840, 2160, 720, 1280, 4f)!!, 1e-4f)
    }

    @Test
    fun zoomBeyondTheSourceSizeIsLeftAlone() {
        assertNull(PreFit.scale(3840, 2160, 720, 1280, 6f))
    }

    @Test
    fun rotatedLargeClipIsFittedByItsUprightSize() {
        val effect = PreFitEffect(720, 1280, 1f)

        assertEquals(Size(720, 1280), effect.configure(2160, 3840))
        assertEquals(Size(720, 405), effect.configure(3840, 2160))
    }

    @Test
    fun smallInputMakesTheEffectANoOp() {
        assertTrue(PreFitEffect(720, 1280, 1f).isNoOp(640, 360))
    }

    @Test
    fun largestPlacementScaleReadsKeyframes() {
        val clip = Clip(id = "c", assetId = "a", startUs = 0, sourceStartUs = 0, sourceEndUs = 4_000_000).copy(
            placement = LayerPlacement(scale = 1.5f),
            keyframes = listOf(
                Keyframe(0, LayerPlacement(scale = 2f), Easing.SMOOTH),
                Keyframe(2_000_000, LayerPlacement(scale = 3f), Easing.SMOOTH),
            ),
        )

        assertEquals(3f, PreFit.largestPlacementScale(clip), 1e-6f)
    }
}
