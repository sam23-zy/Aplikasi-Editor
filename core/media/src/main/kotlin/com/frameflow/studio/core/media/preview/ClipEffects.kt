package com.frameflow.studio.core.media.preview

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.DefaultGainProvider
import androidx.media3.common.audio.GainProcessor
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Crop
import androidx.media3.effect.ScaleAndRotateTransformation
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.CropRect

/** A rectangle in Media3's normalized device coordinates: -1..1, y pointing up. */
internal data class NdcRect(val left: Float, val right: Float, val bottom: Float, val top: Float)

internal fun CropRect.toNdc(): NdcRect = NdcRect(
    left = left * 2f - 1f,
    right = right * 2f - 1f,
    bottom = 1f - bottom * 2f,
    top = 1f - top * 2f,
)

/**
 * The clip's own picture effects, in the order the model defines: rotate, then flip as
 * displayed, then crop. Steps that would change nothing are left out.
 */
@OptIn(UnstableApi::class)
internal fun ClipTransform.videoEffects(): List<Effect> = buildList {
    if (rotationDegrees % 360 != 0) {
        // Media3 turns counter-clockwise; the model turns clockwise.
        add(ScaleAndRotateTransformation.Builder().setRotationDegrees(((360 - rotationDegrees) % 360).toFloat()).build())
    }
    if (flipHorizontal || flipVertical) {
        add(
            ScaleAndRotateTransformation.Builder()
                .setScale(if (flipHorizontal) -1f else 1f, if (flipVertical) -1f else 1f)
                .build(),
        )
    }
    if (!crop.isFull) {
        val ndc = crop.toNdc()
        add(Crop(ndc.left, ndc.right, ndc.bottom, ndc.top))
    }
}

/** One speed for the whole clip. */
@OptIn(UnstableApi::class)
internal class ConstantSpeedProvider(val speed: Float) : SpeedProvider {
    override fun getSpeed(timeUs: Long): Float = speed

    override fun getNextSpeedChangeTimeUs(timeUs: Long): Long = C.TIME_UNSET
}

/** A gain stage for a clip whose volume is not the original level. */
@OptIn(UnstableApi::class)
internal fun volumeProcessors(volume: Float): List<AudioProcessor> =
    if (volume == 1f) emptyList() else listOf(GainProcessor(DefaultGainProvider.Builder(volume).build()))
