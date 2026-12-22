package com.frameflow.studio.core.media.photo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.RectF
import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.UnstableApi
import com.frameflow.studio.core.media.color.Lut3d
import com.frameflow.studio.core.media.color.LutSource
import com.frameflow.studio.core.media.color.PreparedGrade
import com.frameflow.studio.core.media.gl.GradeGlProgram
import com.frameflow.studio.core.media.gl.GradeUniforms
import com.frameflow.studio.core.media.gl.PixelSize
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.ColorGrade
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Draws a photo: its framing (EXIF turn, turns, flips and crop), its colour, then its layers in
 * order. Make, use and release it on one GL thread, with the target framebuffer focused and its
 * viewport set. A base photo that cannot be read throws [PhotoExportException]
 * ([PhotoExportException.Reason.MEDIA_MISSING]); a layer whose picture cannot be read is left out.
 */
@OptIn(UnstableApi::class)
class PhotoRenderer(context: Context, private val lutSource: LutSource) {
    private val decoder = PhotoDecoder(context)
    private val gradeProgram = GradeGlProgram(context)
    private val layerProgram = GlProgram(context, LAYER_VERTEX_SHADER, LAYER_FRAGMENT_SHADER)
    private val mipmaps = GlUtil.getContextMajorVersion() >= 3
    private val maxTextureSize = IntArray(1).also { GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, it, 0) }[0]
    private val storedSizes = HashMap<String, PixelSize>()
    private val textures = object : LinkedHashMap<TextureKey, Texture>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<TextureKey, Texture>): Boolean =
            (size > MAX_CACHED_TEXTURES).also { if (it) eldest.value.delete() }
    }
    private var prepared: PreparedGrade = PreparedGrade.Identity
    private var preparedFor: ColorGrade? = null
    private var preparedLut: Lut3d? = null

    /**
     * Draws [spec] for a screen whose viewport is [output] pixels: the whole picture, decoded once
     * to fit the GPU and kept. [view] is the part of the frame shown (for zoom); [before] leaves
     * out colour and layers.
     */
    fun draw(spec: PhotoSpec, output: PixelSize, view: RectF = FULL, before: Boolean = false) {
        val base = cachedTexture(spec.base, min(PREVIEW_MAX_SIDE, maxTextureSize)) ?: throw PhotoExportException(PhotoExportException.Reason.MEDIA_MISSING)
        val image = spec.base.copy(storedSize = base.stored)
        gradeProgram.setGrade(if (before) PreparedGrade.Identity else prepare(spec.grade))
        drawBasePart(base, FULL, FULL, image, spec.transform, view, output, topRowFirst = false)
        if (!before) drawLayers(spec, image, view, output, topRowFirst = false, forFile = false)
    }

    /**
     * Draws [spec] at full quality into a framebuffer of [output] pixels, top row first (as
     * bitmaps hold it): the frame's part of the picture is read in tiles of at most
     * [maxTileSide] pixels a side, at the detail [output] needs.
     */
    internal fun drawForFile(spec: PhotoSpec, output: PixelSize, maxTileSide: Int) {
        val stored = storedSize(spec.base.uri) ?: throw PhotoExportException(PhotoExportException.Reason.MEDIA_MISSING)
        val image = spec.base.copy(storedSize = stored)
        gradeProgram.setGrade(prepare(spec.grade))
        val region = PhotoGeometry.cropRegion(image, spec.transform)
        val sample = PhotoGeometry.regionSampleSize(region, output)
        val tileSide = min(maxTileSide, maxTextureSize)
        val tiled = decoder.regions(image.uri) { reader ->
            for (tile in PhotoGeometry.tiles(region, stored, sample, tileSide)) {
                val bitmap = reader.decode(tile.texture, sample) ?: throw PhotoExportException(PhotoExportException.Reason.MEDIA_MISSING)
                val texture = upload(bitmap, stored)
                try {
                    drawBasePart(texture, tile.texture.fractionsOf(stored), tile.inner.fractionsOf(stored), image, spec.transform, FULL, output, topRowFirst = true)
                } finally {
                    texture.delete()
                }
            }
        }
        if (tiled == null) {
            // This format cannot be read in parts: read it whole, as large as the GPU takes.
            val wholeSample = max(sample, PhotoGeometry.previewSampleSize(stored, maxTextureSize))
            val bitmap = decoder.decode(image.uri, wholeSample) ?: throw PhotoExportException(PhotoExportException.Reason.MEDIA_MISSING)
            val texture = upload(bitmap, stored)
            try {
                drawBasePart(texture, FULL, FULL, image, spec.transform, FULL, output, topRowFirst = true)
            } finally {
                texture.delete()
            }
        }
        drawLayers(spec, image, FULL, output, topRowFirst = true, forFile = true)
    }

    fun release() {
        textures.values.forEach { it.delete() }
        textures.clear()
        gradeProgram.release()
        layerProgram.delete()
    }

    /** Draws the [inner] part (stored fractions) of the picture held by [texture], which covers [texRect]. */
    private fun drawBasePart(
        texture: Texture,
        texRect: RectF,
        inner: RectF,
        image: PhotoImage,
        transform: ClipTransform,
        view: RectF,
        output: PixelSize,
        topRowFirst: Boolean,
    ) {
        val a = PhotoGeometry.framePoint(image.rotationDegrees, transform, inner.left, inner.top)
        val b = PhotoGeometry.framePoint(image.rotationDegrees, transform, inner.right, inner.bottom)
        val frameCorners = corners(RectF(min(a[0], b[0]), min(a[1], b[1]), max(a[0], b[0]), max(a[1], b[1])))
        val quad = FloatArray(8)
        val source = FloatArray(8)
        for (i in 0 until 4) {
            val x = frameCorners[2 * i]
            val y = frameCorners[2 * i + 1]
            quad[2 * i] = ndcX(x, view)
            quad[2 * i + 1] = ndcY(y, view, topRowFirst)
            val stored = PhotoGeometry.storedPoint(image.rotationDegrees, transform, x, y)
            source[2 * i] = (stored[0] - texRect.left) / texRect.width()
            source[2 * i + 1] = (stored[1] - texRect.top) / texRect.height()
        }
        // The frame as shown, in this texture's pixels, for the sharpening step.
        val cropped = PhotoGeometry.croppedSize(image, transform)
        val density = texture.size.width / (texRect.width() * image.storedSize.width)
        val shown = PixelSize(
            max(1, (cropped.width * view.width() * density).roundToInt()),
            max(1, (cropped.height * view.height() * density).roundToInt()),
        )
        gradeProgram.draw(texture.id, quad, source, frameCorners, GradeUniforms.sourceStep(shown, texture.size, output), texture.mipmapped)
    }

    private fun drawLayers(spec: PhotoSpec, image: PhotoImage, view: RectF, output: PixelSize, topRowFirst: Boolean, forFile: Boolean) {
        if (spec.layers.isEmpty()) return
        val frame = PhotoGeometry.croppedSize(image, spec.transform)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        try {
            for (layerImage in spec.layers) {
                val texture = (if (forFile) layerTextureForFile(layerImage, output) else cachedTexture(layerImage.image, min(PREVIEW_LAYER_MAX_SIDE, maxTextureSize))) ?: continue
                try {
                    val picture = layerImage.image.copy(storedSize = texture.stored)
                    val corners = PhotoGeometry.layerFrameCorners(layerImage.layer, frame, PhotoGeometry.uprightAspect(picture))
                    val quad = FloatArray(8) { i -> if (i % 2 == 0) ndcX(corners[i], view) else ndcY(corners[i], view, topRowFirst) }
                    drawLayer(texture, quad, PhotoGeometry.sourceCorners(picture.rotationDegrees, ClipTransform()), layerImage.layer.opacity)
                } finally {
                    if (forFile) texture.delete()
                }
            }
        } finally {
            GLES20.glDisable(GLES20.GL_BLEND)
        }
    }

    private fun drawLayer(texture: Texture, quad: FloatArray, source: FloatArray, opacity: Float) {
        layerProgram.use()
        layerProgram.setSamplerTexIdUniform("uSource", texture.id, 0)
        layerProgram.setFloatsUniformIfPresent("uOpacity", floatArrayOf(opacity))
        layerProgram.setBufferAttribute("aFramePosition", quad, 2)
        layerProgram.setBufferAttribute("aSourceCoord", source, 2)
        layerProgram.bindAttributesAndUniforms()
        if (texture.mipmapped) GradeGlProgram.useMipmaps(texture.id)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GlUtil.checkGlError()
    }

    /** A layer's picture at the detail it is shown with in [output], within the GPU's limit. */
    private fun layerTextureForFile(layerImage: LayerImage, output: PixelSize): Texture? {
        val stored = storedSize(layerImage.image.uri) ?: return null
        val picture = layerImage.image.copy(storedSize = stored)
        val shownWidth = layerImage.layer.width * output.width
        val shownHeight = shownWidth / PhotoGeometry.uprightAspect(picture)
        val shown = PixelSize(max(1, shownWidth.roundToInt()), max(1, shownHeight.roundToInt()))
        val sample = max(
            PhotoGeometry.regionSampleSize(Rect(0, 0, stored.width, stored.height), shown),
            PhotoGeometry.previewSampleSize(stored, maxTextureSize),
        )
        val bitmap = decoder.decode(picture.uri, sample) ?: return null
        return upload(bitmap, stored)
    }

    private fun cachedTexture(image: PhotoImage, maxSide: Int): Texture? {
        val stored = storedSize(image.uri) ?: return null
        val sample = PhotoGeometry.previewSampleSize(stored, maxSide)
        val key = TextureKey(image.uri, sample)
        textures[key]?.let { return it }
        val bitmap = decoder.decode(image.uri, sample) ?: return null
        return upload(bitmap, stored).also { textures[key] = it }
    }

    private fun storedSize(uri: String): PixelSize? = storedSizes[uri] ?: decoder.bounds(uri)?.also { storedSizes[uri] = it }

    /** Uploads [bitmap] (and recycles it), with mipmaps where the GPU makes them for any size. */
    private fun upload(bitmap: Bitmap, stored: PixelSize): Texture {
        try {
            val id = GlUtil.createTexture(bitmap)
            val texture = Texture(id, PixelSize(bitmap.width, bitmap.height), stored, mipmaps)
            if (mipmaps) {
                try {
                    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id)
                    GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
                    GlUtil.checkGlError()
                } catch (e: GlUtil.GlException) {
                    texture.delete()
                    throw e
                }
            }
            return texture
        } finally {
            bitmap.recycle()
        }
    }

    private fun prepare(grade: ColorGrade): PreparedGrade {
        val lut = grade.filter?.let(lutSource::lut)
        if (grade != preparedFor || lut !== preparedLut) {
            prepared = PreparedGrade.of(grade, lut)
            preparedFor = grade
            preparedLut = lut
        }
        return prepared
    }

    private fun ndcX(frameX: Float, view: RectF): Float = (frameX - view.left) / view.width() * 2f - 1f

    private fun ndcY(frameY: Float, view: RectF, topRowFirst: Boolean): Float {
        val y = (frameY - view.top) / view.height()
        return if (topRowFirst) y * 2f - 1f else 1f - y * 2f
    }

    private fun corners(rect: RectF) = floatArrayOf(rect.left, rect.top, rect.right, rect.top, rect.left, rect.bottom, rect.right, rect.bottom)

    private fun Rect.fractionsOf(size: PixelSize) =
        RectF(left.toFloat() / size.width, top.toFloat() / size.height, right.toFloat() / size.width, bottom.toFloat() / size.height)

    private data class TextureKey(val uri: String, val sampleSize: Int)

    private class Texture(val id: Int, val size: PixelSize, val stored: PixelSize, val mipmapped: Boolean) {
        fun delete() {
            runCatching { GlUtil.deleteTexture(id) }
        }
    }

    companion object {
        /** The whole frame. */
        val FULL: RectF get() = RectF(0f, 0f, 1f, 1f)

        /** The longest side a base photo is decoded at for screens. */
        const val PREVIEW_MAX_SIDE = 4096

        /** The longest side a layer's picture is decoded at for screens. */
        const val PREVIEW_LAYER_MAX_SIDE = 1024

        private const val MAX_CACHED_TEXTURES = 24
        private const val LAYER_VERTEX_SHADER = "shaders/frameflow_layer.vert"
        private const val LAYER_FRAGMENT_SHADER = "shaders/frameflow_layer.frag"
    }
}
