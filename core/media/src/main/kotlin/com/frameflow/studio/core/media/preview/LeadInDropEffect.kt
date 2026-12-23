package com.frameflow.studio.core.media.preview

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.GlObjectsProvider
import androidx.media3.common.GlTextureInfo
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import androidx.media3.effect.PassthroughShaderProgram

/**
 * The first effect of a video trimmed into its file on a layer of the layered preview, where it is
 * started at the key frame before its trim ([MediaItem.ClippingConfiguration.startsAtKeyFrame]):
 * the frames decoded from there are dropped, and the clip shows from [firstFrameUs], its start in
 * the timeline. Started exactly at its trim instead, Media3 would make the layer's previous clip end
 * first, which a layer under the clock never does. Frames kept pass through without a copy.
 */
@OptIn(UnstableApi::class)
class LeadInDropEffect(val firstFrameUs: Long) : GlEffect {

    /** Whether the frame at [presentationTimeUs] is shown: a frame within [SLACK_US] of the start, whatever the rounding of times, is its first. */
    fun keeps(presentationTimeUs: Long): Boolean = presentationTimeUs >= firstFrameUs - SLACK_US

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = DropProgram(this)

    private class DropProgram(private val effect: LeadInDropEffect) : PassthroughShaderProgram() {
        override fun queueInputFrame(glObjectsProvider: GlObjectsProvider, inputTexture: GlTextureInfo, presentationTimeUs: Long) {
            if (effect.keeps(presentationTimeUs)) {
                super.queueInputFrame(glObjectsProvider, inputTexture, presentationTimeUs)
            } else {
                inputListener.onInputFrameProcessed(inputTexture)
                inputListener.onReadyToAcceptInputFrame()
            }
        }
    }

    private companion object {
        const val SLACK_US = 1_000L
    }
}
