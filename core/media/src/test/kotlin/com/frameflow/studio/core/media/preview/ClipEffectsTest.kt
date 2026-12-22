package com.frameflow.studio.core.media.preview

import androidx.media3.common.C
import androidx.media3.common.audio.GainProcessor
import androidx.media3.common.util.Size
import androidx.media3.effect.Crop
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.CropRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ClipEffectsTest {

    @Test
    fun toNdc_convertsAYDownRectToMedia3Coordinates() {
        assertEquals(NdcRect(left = -1f, right = 0f, bottom = -1f, top = 0.5f), CropRect(0f, 0.25f, 0.5f, 1f).toNdc())
    }

    @Test
    fun videoEffects_areRotateThenFlipThenCrop() {
        val effects = ClipTransform(90, flipHorizontal = true, crop = CropRect(0f, 0f, 0.5f, 1f)).videoEffects()

        assertEquals(3, effects.size)
        val rotate = effects[0] as ScaleAndRotateTransformation
        // Media3 turns counter-clockwise: a quarter turn clockwise is 270°.
        assertEquals(270f, rotate.rotationDegrees)
        assertEquals(1f to 1f, rotate.scaleX to rotate.scaleY)
        val flip = effects[1] as ScaleAndRotateTransformation
        assertEquals(0f, flip.rotationDegrees)
        assertEquals(-1f to 1f, flip.scaleX to flip.scaleY)
        // The left half of a 640×480 frame.
        assertEquals(Size(320, 480), (effects[2] as Crop).configure(640, 480))
    }

    @Test
    fun videoEffects_leaveOutStepsThatChangeNothing() {
        assertEquals(emptyList<Any>(), ClipTransform().videoEffects())
        val flipOnly = ClipTransform(flipVertical = true).videoEffects().single() as ScaleAndRotateTransformation
        assertEquals(1f to -1f, flipOnly.scaleX to flipOnly.scaleY)
        assertTrue(ClipTransform(crop = CropRect(0.25f, 0f, 1f, 1f)).videoEffects().single() is Crop)
    }

    @Test
    fun constantSpeedNeverChanges() {
        val provider = ConstantSpeedProvider(2f)

        assertEquals(2f, provider.getSpeed(0))
        assertEquals(2f, provider.getSpeed(5_000_000))
        assertEquals(C.TIME_UNSET, provider.getNextSpeedChangeTimeUs(0))
    }

    @Test
    fun volumeProcessors_onlyWhenTheLevelChanges() {
        assertEquals(emptyList<Any>(), volumeProcessors(1f))
        assertTrue(volumeProcessors(0.5f).single() is GainProcessor)
    }
}
