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
import com.frameflow.studio.core.model.CropRect
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The GPU passes of a cut-out photo: the subject over a colour, another photo or the photo
 * blurred ([composite]), or, with nothing behind it, the finished frame made see-through outside
 * the subject ([drawAlpha]). The subject's coverage is `smoothstep(c − h, c + h, mask)`, with
 * `c = 0.5 − 0.4·edge` and `h = 0.05 + 0.25·feather`, as the cut-out tool's own preview reckons it.
 * Make, use and release it on one GL thread.
 */
@OptIn(UnstableApi::class)
internal class CutoutPass(private val context: Context) {
    private var cutoutProgram: GlProgram? = null
    private var blurProgram: GlProgram? = null
    private var alphaProgram: GlProgram? = null
    private var blurTargets: BlurTargets? = null

    /** Where a frame point (fractions, y down) reads a picture: `origin + x·xAxis + y·yAxis`. */
    class Affine(val origin: FloatArray, val xAxis: FloatArray, val yAxis: FloatArray)

    /** What shows behind the subject. */
    sealed interface Behind {
        data class Colour(val argb: Long) : Behind

        /** The texture [textureId], read through [affine]. */
        class Picture(val textureId: Int, val affine: Affine) : Behind
    }

    /**
     * The framed photo in [photoTexture] (a pass texture of [frame]) blurred by [radius] frame
     * pixels, at a reduced size where the radius is at most [MAX_BLUR_TEXELS], read like a pass
     * texture. Leaves its own framebuffer bound.
     */
    fun blur(photoTexture: Int, frame: PixelSize, radius: Float): Int {
        val shrink = max(1f, max(radius / MAX_BLUR_TEXELS, max(frame.width, frame.height).toFloat() / BLUR_MAX_SIDE))
        val small = PixelSize(max(1, (frame.width / shrink).roundToInt()), max(1, (frame.height / shrink).roundToInt()))
        val texels = radius / shrink
        val targets = blurTargets?.takeIf { it.small == small && it.tallHeight == frame.height } ?: run {
            blurTargets?.delete()
            BlurTargets(small, frame.height).also { blurTargets = it }
        }
        // Across, from the whole photo into a picture as narrow as the result; then down.
        targets.focusTall()
        blurPass(photoTexture, floatArrayOf(1f / small.width, 0f), texels)
        targets.focusSmall()
        blurPass(targets.tall, floatArrayOf(0f, 1f / small.height), texels)
        return targets.small2
    }

    /**
     * Draws into the focused frame-sized pass the photo in [photoTexture] over [behind], each
     * point as covered as [mask] (read through [maskAffine]) says.
     */
    fun composite(photoTexture: Int, mask: Int, maskAffine: Affine, feather: Float, edge: Float, behind: Behind) {
        val program = cutoutProgram ?: GlProgram(context, VERTEX_SHADER, CUTOUT_SHADER).also { cutoutProgram = it }
        program.use()
        program.setSamplerTexIdUniform("uSource", photoTexture, 0)
        program.setSamplerTexIdUniform("uMask", mask, 1)
        program.setAffine("uMask", maskAffine)
        when (behind) {
            is Behind.Colour -> {
                val argb = behind.argb
                program.setSamplerTexIdUniform("uBackground", mask, 2)
                program.setAffine("uBack", PASS_AFFINE)
                program.setFloatsUniform(
                    "uColour",
                    floatArrayOf(((argb shr 16) and 0xFF) / 255f, ((argb shr 8) and 0xFF) / 255f, (argb and 0xFF) / 255f, 1f),
                )
                program.setFloatsUniform("uMode", floatArrayOf(0f))
            }
            is Behind.Picture -> {
                program.setSamplerTexIdUniform("uBackground", behind.textureId, 2)
                program.setAffine("uBack", behind.affine)
                program.setFloatsUniform("uColour", floatArrayOf(0f, 0f, 0f, 1f))
                program.setFloatsUniform("uMode", floatArrayOf(1f))
            }
        }
        program.setFloatsUniform("uCentre", floatArrayOf(centre(edge)))
        program.setFloatsUniform("uHalfWidth", floatArrayOf(halfWidth(feather)))
        program.setBufferAttribute("aFramePosition", GradeGlProgram.FULL_QUAD, 2)
        program.setBufferAttribute("aSourceCoord", GradeGlProgram.FULL_FRAME, 2)
        program.bindAttributesAndUniforms()
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GlUtil.checkGlError()
    }

    /**
     * Draws the finished frame in [sourceTexture] into [quad] of the target, premultiplied by the
     * subject's coverage: [mask] read through the perspective [homography] (row-major, from frame
     * fractions to picture fractions) and then [maskAffine]. Blend with ONE, ONE_MINUS_SRC_ALPHA.
     */
    fun drawAlpha(sourceTexture: Int, quad: FloatArray, mask: Int, maskAffine: Affine, homography: FloatArray, feather: Float, edge: Float) {
        val program = alphaProgram ?: GlProgram(context, VERTEX_SHADER, ALPHA_SHADER).also { alphaProgram = it }
        program.use()
        program.setSamplerTexIdUniform("uSource", sourceTexture, 0)
        program.setSamplerTexIdUniform("uMask", mask, 1)
        program.setAffine("uMask", maskAffine)
        program.setFloatsUniform("uRow0", homography.copyOfRange(0, 3))
        program.setFloatsUniform("uRow1", homography.copyOfRange(3, 6))
        program.setFloatsUniform("uRow2", homography.copyOfRange(6, 9))
        program.setFloatsUniform("uCentre", floatArrayOf(centre(edge)))
        program.setFloatsUniform("uHalfWidth", floatArrayOf(halfWidth(feather)))
        program.setBufferAttribute("aFramePosition", quad, 2)
        program.setBufferAttribute("aSourceCoord", GradeGlProgram.FULL_FRAME, 2)
        program.bindAttributesAndUniforms()
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GlUtil.checkGlError()
    }

    fun release() {
        blurTargets?.delete()
        blurTargets = null
        cutoutProgram?.delete()
        cutoutProgram = null
        blurProgram?.delete()
        blurProgram = null
        alphaProgram?.delete()
        alphaProgram = null
    }

    /** One direction of the blur, from [source] over the whole focused viewport, keeping its way up. */
    private fun blurPass(source: Int, step: FloatArray, texels: Float) {
        val program = blurProgram ?: GlProgram(context, VERTEX_SHADER, BLUR_SHADER).also { blurProgram = it }
        program.use()
        program.setSamplerTexIdUniform("uSource", source, 0)
        program.setFloatsUniform("uStep", step)
        program.setFloatsUniform("uRadius", floatArrayOf(texels))
        program.setBufferAttribute("aFramePosition", GradeGlProgram.FULL_QUAD, 2)
        program.setBufferAttribute("aSourceCoord", GradeGlProgram.MEDIA3_CORNERS, 2)
        program.bindAttributesAndUniforms()
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GlUtil.checkGlError()
    }

    private fun GlProgram.setAffine(prefix: String, affine: Affine) {
        setFloatsUniform("${prefix}Origin", affine.origin)
        setFloatsUniform("${prefix}X", affine.xAxis)
        setFloatsUniform("${prefix}Y", affine.yAxis)
    }

    /** The blur's two pictures: as narrow as the result and the frame's height, then the result. */
    private class BlurTargets(val small: PixelSize, val tallHeight: Int) {
        var tall = 0
        var small2 = 0
        private var tallBuffer = 0
        private var smallBuffer = 0

        init {
            try {
                tall = GlUtil.createTexture(small.width, tallHeight, false)
                tallBuffer = GlUtil.createFboForTexture(tall)
                small2 = GlUtil.createTexture(small.width, small.height, false)
                smallBuffer = GlUtil.createFboForTexture(small2)
            } catch (e: GlUtil.GlException) {
                delete()
                throw e
            }
        }

        fun focusTall() = GlUtil.focusFramebufferUsingCurrentContext(tallBuffer, small.width, tallHeight)

        fun focusSmall() = GlUtil.focusFramebufferUsingCurrentContext(smallBuffer, small.width, small.height)

        fun delete() {
            if (tallBuffer != 0) runCatching { GlUtil.deleteFbo(tallBuffer) }
            if (smallBuffer != 0) runCatching { GlUtil.deleteFbo(smallBuffer) }
            if (tall != 0) runCatching { GlUtil.deleteTexture(tall) }
            if (small2 != 0) runCatching { GlUtil.deleteTexture(small2) }
            tallBuffer = 0
            smallBuffer = 0
            tall = 0
            small2 = 0
        }
    }

    companion object {
        /** The most texels the blur reaches out at the size it is made. */
        const val MAX_BLUR_TEXELS = 16f

        /** The longest side the blur is made at: a blurred background needs no more detail. */
        const val BLUR_MAX_SIDE = 1024f

        /** Reads a pass texture, which holds the frame upright (top row at v = 1). */
        val PASS_AFFINE = Affine(floatArrayOf(0f, 1f), floatArrayOf(1f, 0f), floatArrayOf(0f, -1f))

        /** The perspective of a photo without one. */
        val IDENTITY_HOMOGRAPHY = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)

        fun centre(edge: Float): Float = 0.5f - 0.4f * edge

        fun halfWidth(feather: Float): Float = 0.05f + 0.25f * feather

        /** How far the blur reaches, in pixels of [frame]: 4% of its short side at full [amount]. */
        fun blurRadius(amount: Float, frame: PixelSize): Float = amount * 0.04f * min(frame.width, frame.height)

        /** The affine that [map] (frame fractions to picture fractions) is, from three points of it. */
        fun affine(map: (Float, Float) -> FloatArray): Affine {
            val origin = map(0f, 0f)
            val right = map(1f, 0f)
            val down = map(0f, 1f)
            return Affine(origin, floatArrayOf(right[0] - origin[0], right[1] - origin[1]), floatArrayOf(down[0] - origin[0], down[1] - origin[1]))
        }

        /** How the upright mask is read: through the photo's framing, as a picture never turned by EXIF. */
        fun maskAffine(transform: ClipTransform): Affine = affine { x, y -> PhotoGeometry.storedPoint(0, transform, x, y) }

        /** How [image] is read to cover a frame of [frameAspect], upright and centred. */
        fun coverAffine(image: PhotoImage, frameAspect: Float): Affine {
            val crop = coverCrop(PhotoGeometry.uprightAspect(image), frameAspect)
            return affine { x, y -> PhotoGeometry.storedPoint(image.rotationDegrees, ClipTransform(crop = crop), x, y) }
        }

        /** The centred part of a picture of [pictureAspect] that covers a frame of [frameAspect]. */
        fun coverCrop(pictureAspect: Float, frameAspect: Float): CropRect =
            if (pictureAspect > frameAspect) {
                val width = frameAspect / pictureAspect
                CropRect((1f - width) / 2f, 0f, (1f + width) / 2f, 1f)
            } else {
                val height = pictureAspect / frameAspect
                CropRect(0f, (1f - height) / 2f, 1f, (1f + height) / 2f)
            }

        private const val VERTEX_SHADER = "shaders/frameflow_layer.vert"
        private const val CUTOUT_SHADER = "shaders/frameflow_cutout.frag"
        private const val BLUR_SHADER = "shaders/frameflow_blur.frag"
        private const val ALPHA_SHADER = "shaders/frameflow_alpha.frag"
    }
}
