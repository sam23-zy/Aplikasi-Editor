package com.frameflow.studio.core.media.device

import android.content.Context
import android.graphics.Color
import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.GlObjectsProvider
import androidx.media3.common.GlTextureInfo
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import androidx.media3.effect.PassthroughShaderProgram
import androidx.media3.transformer.Composition
import androidx.media3.transformer.Effects
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * The last composition effect: notes the colour at the middle of every composited frame with its
 * composition time. It shows what the preview renders whatever the speed of the device; a slow GPU
 * shows the same frames later (or drops some), never different ones.
 */
@OptIn(UnstableApi::class)
internal class CompositedColours : GlEffect {
    /** Each composited frame's composition time and colour, in the order they were composited. */
    val frames = ConcurrentLinkedQueue<Pair<Long, Int>>()

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = object : PassthroughShaderProgram() {
        override fun queueInputFrame(glObjectsProvider: GlObjectsProvider, inputTexture: GlTextureInfo, presentationTimeUs: Long) {
            frames += presentationTimeUs to centreOf(inputTexture)
            super.queueInputFrame(glObjectsProvider, inputTexture, presentationTimeUs)
        }
    }

    private fun centreOf(texture: GlTextureInfo): Int {
        val ownFbo = texture.fboId == C.INDEX_UNSET
        val fbo = if (ownFbo) GlUtil.createFboForTexture(texture.texId) else texture.fboId
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo)
        val pixel = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder())
        GLES20.glReadPixels(texture.width / 2, texture.height / 2, 1, 1, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixel)
        if (ownFbo) GlUtil.deleteFbo(fbo)
        return Color.rgb(pixel.get(0).toInt() and 0xFF, pixel.get(1).toInt() and 0xFF, pixel.get(2).toInt() and 0xFF)
    }
}

/** [this] with [effect] after its own composition effects. */
@OptIn(UnstableApi::class)
internal fun Composition.withLastVideoEffect(effect: GlEffect): Composition =
    Composition.Builder(sequences)
        .setEffects(Effects(effects.audioProcessors, effects.videoEffects + effect))
        .setHdrMode(hdrMode)
        .setVideoCompositorSettings(videoCompositorSettings)
        .build()
