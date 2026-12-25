package com.frameflow.studio.core.media.photo

import android.content.Context
import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.UnstableApi
import com.frameflow.studio.core.media.gl.GradeGlProgram
import com.frameflow.studio.core.media.gl.PixelSize
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.FaceShape
import com.frameflow.studio.core.model.PhotoRetouch

/**
 * The GPU pass of a portrait retouch, drawn on the framed and graded photo before its cut-out,
 * perspective and effects. [prepare] makes, at the masks' size ([RetouchMasks.sizeFor]), the
 * photo smoothed by an edge-preserving blur (reaching 2% of the largest face's width, colour
 * sigma [RANGE]) and its wide average (a Gaussian reaching 4%); [draw] then mixes them in by each
 * strength times its mask: smooth and even tone in the skin, light and contrast in the eyes, less
 * yellow and more light in the inner mouth. The masks are kept while the faces, the framing and
 * their size stay. Make, use and release it on one GL thread.
 */
@OptIn(UnstableApi::class)
internal class RetouchPass(private val context: Context) {
    private var smoothingProgram: GlProgram? = null
    private var retouchProgram: GlProgram? = null
    private val wide = PassBlur(context)
    private var targets: Targets? = null
    private var masks: Masks? = null

    /** What [draw] reads: the masks, the smoothed photo and its wide average. */
    class Inputs internal constructor(val masks: Int, val smoothed: Int, val average: Int)

    /**
     * Makes, in its own framebuffers, what retouching [photo] (a pass texture of [frame]) reads.
     * Leaves its own framebuffer bound.
     */
    fun prepare(photo: Int, frame: PixelSize, retouch: PhotoRetouch, transform: ClipTransform): Inputs {
        val masks = masksFor(retouch, transform, frame)
        val size = masks.size
        val targets = targets?.takeIf { it.size == size } ?: run {
            targets?.delete()
            Targets(size).also { targets = it }
        }
        val faceWidth = RetouchMasks.largestFaceWidth(retouch, transform, size)
        val across = floatArrayOf(1f / size.width, 0f)
        val down = floatArrayOf(0f, 1f / size.height)
        val reach = (SMOOTH_REACH * faceWidth).coerceIn(1f, PassBlur.MAX_TEXELS)
        // The photo at the masks' size, then smoothed across and down.
        targets.focus(COPY)
        smooth(photo, across, radius = 0f)
        targets.focus(ACROSS)
        smooth(targets.textures[COPY], across, reach)
        targets.focus(SMOOTHED)
        smooth(targets.textures[ACROSS], down, reach)
        val average = wide.blur(targets.textures[COPY], size, (EVEN_REACH * faceWidth).coerceAtLeast(1f))
        return Inputs(masks.texture, targets.textures[SMOOTHED], average)
    }

    /** Draws [photo] retouched into the whole focused frame-sized pass. */
    fun draw(photo: Int, inputs: Inputs, retouch: PhotoRetouch) {
        val program = retouchProgram ?: GlProgram(context, VERTEX_SHADER, RETOUCH_SHADER).also { retouchProgram = it }
        program.use()
        program.setSamplerTexIdUniform("uSource", photo, 0)
        program.setSamplerTexIdUniform("uMasks", inputs.masks, 1)
        program.setSamplerTexIdUniform("uSmoothed", inputs.smoothed, 2)
        program.setSamplerTexIdUniform("uAverage", inputs.average, 3)
        program.setFloatsUniform("uSmooth", floatArrayOf(retouch.smooth))
        program.setFloatsUniform("uEven", floatArrayOf(retouch.even))
        program.setFloatsUniform("uEyes", floatArrayOf(retouch.eyes))
        program.setFloatsUniform("uTeeth", floatArrayOf(retouch.teeth))
        program.setBufferAttribute("aFramePosition", GradeGlProgram.FULL_QUAD, 2)
        program.setBufferAttribute("aSourceCoord", GradeGlProgram.FULL_FRAME, 2)
        program.bindAttributesAndUniforms()
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GlUtil.checkGlError()
    }

    fun release() {
        masks?.delete()
        masks = null
        targets?.delete()
        targets = null
        wide.release()
        smoothingProgram?.delete()
        smoothingProgram = null
        retouchProgram?.delete()
        retouchProgram = null
    }

    /** One direction of the edge-preserving blur from [source] over the whole focused viewport, keeping its way up. */
    private fun smooth(source: Int, step: FloatArray, radius: Float) {
        val program = smoothingProgram ?: GlProgram(context, VERTEX_SHADER, SMOOTHING_SHADER).also { smoothingProgram = it }
        program.use()
        program.setSamplerTexIdUniform("uSource", source, 0)
        program.setFloatsUniform("uStep", step)
        program.setFloatsUniform("uRadius", floatArrayOf(radius))
        program.setFloatsUniform("uRange", floatArrayOf(RANGE))
        program.setBufferAttribute("aFramePosition", GradeGlProgram.FULL_QUAD, 2)
        program.setBufferAttribute("aSourceCoord", GradeGlProgram.MEDIA3_CORNERS, 2)
        program.bindAttributesAndUniforms()
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GlUtil.checkGlError()
    }

    /** The masks of [retouch] for [transform] and a frame of [frame] pixels, drawn again only when they change. */
    private fun masksFor(retouch: PhotoRetouch, transform: ClipTransform, frame: PixelSize): Masks {
        val size = RetouchMasks.sizeFor(frame)
        val key = MasksKey(retouch.faces, transform, size)
        masks?.let { if (it.key == key) return it }
        masks?.delete()
        masks = null
        val bitmap = RetouchMasks.draw(retouch, transform, frame)
        val texture = try {
            GlUtil.createTexture(bitmap)
        } finally {
            bitmap.recycle()
        }
        return Masks(key, texture, size).also { masks = it }
    }

    private data class MasksKey(val faces: List<FaceShape>, val transform: ClipTransform, val size: PixelSize)

    private class Masks(val key: MasksKey, val texture: Int, val size: PixelSize) {
        fun delete() {
            runCatching { GlUtil.deleteTexture(texture) }
        }
    }

    /** Three textures of [size] with a framebuffer each: the photo copied, smoothed across, and smoothed. */
    private class Targets(val size: PixelSize) {
        val textures = IntArray(3)
        private val framebuffers = IntArray(3)

        init {
            try {
                for (i in 0 until 3) {
                    textures[i] = GlUtil.createTexture(size.width, size.height, false)
                    framebuffers[i] = GlUtil.createFboForTexture(textures[i])
                }
            } catch (e: GlUtil.GlException) {
                delete()
                throw e
            }
        }

        fun focus(index: Int) = GlUtil.focusFramebufferUsingCurrentContext(framebuffers[index], size.width, size.height)

        fun delete() {
            for (i in 0 until 3) {
                if (framebuffers[i] != 0) runCatching { GlUtil.deleteFbo(framebuffers[i]) }
                if (textures[i] != 0) runCatching { GlUtil.deleteTexture(textures[i]) }
                framebuffers[i] = 0
                textures[i] = 0
            }
        }
    }

    companion object {
        /** The colour distance (RGB, 0..1) over which the smoothing stops mixing: its range sigma. */
        const val RANGE = 0.08f

        /** How far the smoothing reaches, as a share of the largest face's width. */
        const val SMOOTH_REACH = 0.02f

        /** How far the wide average for even tone reaches, as a share of the largest face's width. */
        const val EVEN_REACH = 0.04f

        private const val COPY = 0
        private const val ACROSS = 1
        private const val SMOOTHED = 2
        private const val VERTEX_SHADER = "shaders/frameflow_layer.vert"
        private const val SMOOTHING_SHADER = "shaders/frameflow_retouch_blur.frag"
        private const val RETOUCH_SHADER = "shaders/frameflow_retouch.frag"
    }
}
