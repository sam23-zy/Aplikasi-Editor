package com.frameflow.studio.core.media.photo

import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.core.graphics.createBitmap
import androidx.core.graphics.set
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.UnstableApi
import com.frameflow.studio.core.media.gl.PixelSize

/**
 * The grey checkerboard a screen shows behind the see-through parts of a photo: squares of
 * [squarePx] pixels in #2A2A2A and #3A3A3A, fixed to the screen. A 2×2 texture repeated; make,
 * use and release it on one GL thread.
 */
@OptIn(UnstableApi::class)
internal class Checkerboard(private val squarePx: Float) {
    private var texture = 0

    /** The texture, made when first asked for. */
    fun texture(): Int {
        if (texture != 0) return texture
        val tile = createBitmap(2, 2).apply {
            this[0, 0] = DARK
            this[1, 0] = LIGHT
            this[0, 1] = LIGHT
            this[1, 1] = DARK
        }
        try {
            val id = GlUtil.createTexture(tile)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_REPEAT)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_REPEAT)
            GlUtil.checkGlError()
            texture = id
            return id
        } finally {
            tile.recycle()
        }
    }

    /** Where each corner of [quad] (in NDC, as drawn into an [output]-pixel viewport) reads the texture. */
    fun sourceCorners(quad: FloatArray, output: PixelSize): FloatArray {
        val tile = 2f * squarePx.coerceAtLeast(1f)
        return FloatArray(8) { i ->
            if (i % 2 == 0) (quad[i] + 1f) / 2f * output.width / tile else (1f - quad[i]) / 2f * output.height / tile
        }
    }

    fun release() {
        if (texture != 0) runCatching { GlUtil.deleteTexture(texture) }
        texture = 0
    }

    private companion object {
        const val DARK = 0xFF2A2A2A.toInt()
        const val LIGHT = 0xFF3A3A3A.toInt()
    }
}
