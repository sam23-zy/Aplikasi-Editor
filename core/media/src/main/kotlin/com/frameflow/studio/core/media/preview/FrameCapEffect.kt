package com.frameflow.studio.core.media.preview

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.GlObjectsProvider
import androidx.media3.common.GlTextureInfo
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import androidx.media3.effect.PassthroughShaderProgram
import kotlin.math.floor

/**
 * Keeps at most one frame in each 1/[maxFrameRate] of a second of a clip, counted from the clip's
 * first frame. Faster footage is reduced to the rate; footage at or below it keeps every frame, and
 * no frame is moved or made up.
 *
 * Media3's own frame-drop effect keeps every frame unless the rate is below two thirds of the
 * footage's, so 30 fps footage stays at 30 fps when 24 or 25 is chosen.
 */
internal class FrameCap(maxFrameRate: Int) {
    private val slotUs = 1_000_000.0 / maxFrameRate
    private var firstUs = UNSET
    private var lastSlot = Long.MIN_VALUE

    /** Whether the frame shown at [presentationTimeUs] is kept. Frames come in the order they are shown. */
    fun keep(presentationTimeUs: Long): Boolean {
        if (firstUs == UNSET) firstUs = presentationTimeUs
        val slot = floor((presentationTimeUs - firstUs) / slotUs + SLOT_OFFSET).toLong()
        if (slot <= lastSlot) return false
        lastSlot = slot
        return true
    }

    /** Starts counting again from the next frame, as each clip does. */
    fun reset() {
        firstUs = UNSET
        lastSlot = Long.MIN_VALUE
    }

    private companion object {
        const val UNSET = Long.MIN_VALUE

        /** Slots start a quarter early, so footage at twice the rate (60 to 30) never sits on a slot's edge. */
        const val SLOT_OFFSET = 0.25
    }
}

/** Reduces a clip's frames to at most [maxFrameRate] a second; see [FrameCap]. */
@OptIn(UnstableApi::class)
internal class FrameCapEffect(val maxFrameRate: Int) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        FrameCapShaderProgram(FrameCap(maxFrameRate))
}

/** Passes on the frames its [cap] keeps and hands the others straight back. */
@OptIn(UnstableApi::class)
private class FrameCapShaderProgram(private val cap: FrameCap) : PassthroughShaderProgram() {
    override fun queueInputFrame(glObjectsProvider: GlObjectsProvider, inputTexture: GlTextureInfo, presentationTimeUs: Long) {
        if (cap.keep(presentationTimeUs)) {
            super.queueInputFrame(glObjectsProvider, inputTexture, presentationTimeUs)
        } else {
            inputListener.onInputFrameProcessed(inputTexture)
            inputListener.onReadyToAcceptInputFrame()
        }
    }

    override fun signalEndOfCurrentInputStream() {
        super.signalEndOfCurrentInputStream()
        cap.reset()
    }

    override fun flush() {
        super.flush()
        cap.reset()
    }
}
