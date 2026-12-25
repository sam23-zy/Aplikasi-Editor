package com.frameflow.studio.core.media.photo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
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
import com.frameflow.studio.core.media.effects.EffectProgram
import com.frameflow.studio.core.media.gl.GradeGlProgram
import com.frameflow.studio.core.media.gl.GradeUniforms
import com.frameflow.studio.core.media.gl.PixelSize
import com.frameflow.studio.core.media.text.TextRenderer
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.CutoutBackground
import com.frameflow.studio.core.model.EffectChoice
import com.frameflow.studio.core.model.EffectKind
import com.frameflow.studio.core.model.Perspective
import com.frameflow.studio.core.model.PhotoBorder
import com.frameflow.studio.core.model.PhotoText
import java.util.Collections
import java.util.EnumMap
import java.util.IdentityHashMap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Draws a photo: its framing (EXIF turn, turns, flips and crop) and colour, its retouching, its
 * cut-out, its perspective and effects, then its layers, its texts and its border, in that order. Make, use and
 * release it on one GL thread, with the target framebuffer focused and its viewport set. A base
 * photo that cannot be read throws [PhotoExportException] ([PhotoExportException.Reason.MEDIA_MISSING]);
 * a layer whose picture cannot be read is left out, and so is a cut-out whose mask cannot be read.
 *
 * Retouching, a cut-out, perspective and effects work on the whole frame: the picture is drawn upright (as GL
 * textures hold it) into a frame-sized texture, each pass draws it into the other of two such
 * textures, and the last is drawn into the target, blended as premultiplied colour. A cut-out with
 * something behind it is drawn over it before the perspective; one with nothing behind it makes
 * the finished frame see-through outside the subject as it is drawn into the target, through the
 * same framing and perspective, so effects never meet a see-through picture. Effects show as they
 * do at a clip's start.
 */
@OptIn(UnstableApi::class)
class PhotoRenderer(context: Context, private val lutSource: LutSource, private val texts: TextRenderer) {
    private val context = context.applicationContext
    private val decoder = PhotoDecoder(context)
    private val gradeProgram = GradeGlProgram(context)
    private val layerProgram = GlProgram(context, LAYER_VERTEX_SHADER, LAYER_FRAGMENT_SHADER)
    private var perspectiveProgram: GlProgram? = null
    private val effectPrograms = EnumMap<EffectKind, EffectProgram>(EffectKind::class.java)
    private var passes: Passes? = null
    private val cutoutPass = CutoutPass(context)
    private val retouchPass = RetouchPass(context)
    private val checkerboard = Checkerboard(CHECKER_SQUARE_DP * context.resources.displayMetrics.density)

    /** Drawn texts on the GPU, by the drawing they hold; those not drawn by the last screen draw are deleted. */
    private val textTextures = IdentityHashMap<Bitmap, Texture>()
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
     * to fit the GPU and kept. [view] is the part of the frame shown (for zoom): with perspective
     * or effects the whole frame is drawn at the detail shown, up to [PREVIEW_PASS_MAX_SIDE] pixels
     * a side, and its part in [view] shown. [before] keeps the framing (crop, turns and
     * perspective) and leaves out colour, retouching, the cut-out, effects, layers, texts and the
     * border. A see-through photo shows a grey checkerboard behind it.
     */
    fun draw(spec: PhotoSpec, output: PixelSize, view: RectF = FULL, before: Boolean = false) {
        val shown = if (before) spec.copy(cutout = null, retouch = null, effects = emptyList()) else spec
        val base = cachedTexture(shown.base, min(PREVIEW_MAX_SIDE, maxTextureSize)) ?: throw PhotoExportException(PhotoExportException.Reason.MEDIA_MISSING)
        val image = shown.base.copy(storedSize = base.stored)
        gradeProgram.setGrade(if (before) PreparedGrade.Identity else prepare(shown.grade))
        val cropped = PhotoGeometry.croppedSize(image, shown.transform)
        if (shown.isTransparent) drawCheckerboard(view, output)
        if (!shown.needsPasses) {
            dropPasses()
            drawBasePart(base, FULL, FULL, image, shown.transform, view, output, topRowFirst = false)
        } else {
            val frame = frameAtDetail(cropped, output, view)
            drawThroughPasses(frame, shown, view, output, topRowFirst = false, forFile = false) {
                drawBasePart(base, FULL, FULL, image, shown.transform, FULL, frame, topRowFirst = false)
            }
        }
        if (!before) {
            drawLayers(spec, image, view, output, topRowFirst = false, forFile = false)
            drawTexts(spec.texts, frameAtDetail(cropped, output, view), view, topRowFirst = false, forFile = false)
            spec.border?.let { drawBorder(it, cropped, view, output, topRowFirst = false) }
        }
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
        if (spec.needsPasses) {
            drawThroughPasses(output, spec, FULL, output, topRowFirst = true, forFile = true) {
                drawBaseForFile(spec, image, output, maxTileSide, topRowFirst = false)
            }
        } else {
            drawBaseForFile(spec, image, output, maxTileSide, topRowFirst = true)
        }
        drawLayers(spec, image, FULL, output, topRowFirst = true, forFile = true)
        drawTexts(spec.texts, output, FULL, topRowFirst = true, forFile = true)
        spec.border?.let { drawBorder(it, output, FULL, output, topRowFirst = true) }
    }

    fun release() {
        textures.values.forEach { it.delete() }
        textures.clear()
        textTextures.values.forEach { it.delete() }
        textTextures.clear()
        dropPasses()
        cutoutPass.release()
        retouchPass.release()
        checkerboard.release()
        effectPrograms.values.forEach { it.release() }
        effectPrograms.clear()
        perspectiveProgram?.delete()
        perspectiveProgram = null
        gradeProgram.release()
        layerProgram.delete()
    }

    /** The frame's part of the picture at the detail [output] needs, read in tiles of at most [maxTileSide] pixels a side. */
    private fun drawBaseForFile(spec: PhotoSpec, image: PhotoImage, output: PixelSize, maxTileSide: Int, topRowFirst: Boolean) {
        val stored = image.storedSize
        val region = PhotoGeometry.cropRegion(image, spec.transform)
        val sample = PhotoGeometry.regionSampleSize(region, output)
        val tileSide = min(maxTileSide, maxTextureSize)
        val tiled = decoder.regions(image.uri) { reader ->
            for (tile in PhotoGeometry.tiles(region, stored, sample, tileSide)) {
                val bitmap = reader.decode(tile.texture, sample) ?: throw PhotoExportException(PhotoExportException.Reason.MEDIA_MISSING)
                val texture = upload(bitmap, stored)
                try {
                    drawBasePart(texture, tile.texture.fractionsOf(stored), tile.inner.fractionsOf(stored), image, spec.transform, FULL, output, topRowFirst)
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
                drawBasePart(texture, FULL, FULL, image, spec.transform, FULL, output, topRowFirst)
            } finally {
                texture.delete()
            }
        }
    }

    /**
     * Draws the picture through frame-sized passes: [drawBase] draws it upright into a [frame]-pixel
     * texture, the retouch works on its faces (when a strength shows), the cut-out puts what is
     * behind the subject in (when something is), the perspective
     * warps it, and each effect that shows is drawn over it in turn, at time 0; the result is drawn
     * into the target, at [view], as the base alone would have been, and see-through outside the
     * subject when nothing is behind it. [forFile] reads the cut-out's pictures at the detail
     * [output] needs and lets them go afterwards; a screen keeps them.
     */
    private fun drawThroughPasses(
        frame: PixelSize,
        spec: PhotoSpec,
        view: RectF,
        output: PixelSize,
        topRowFirst: Boolean,
        forFile: Boolean,
        drawBase: () -> Unit,
    ) {
        // Read first: making the passes binds their framebuffers, which must not be taken for the target.
        val target = GlState.current()
        val cutout = spec.cutout
        val inputs = cutout?.let { cutoutInputs(it, spec, frame, forFile) }
        try {
            val transparent = inputs != null && spec.isTransparent
            val passes = passesOf(frame)
            var current = 0
            try {
                GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
                GLES20.glDisable(GLES20.GL_BLEND)
                passes.focus(current)
                GLES20.glClearColor(0f, 0f, 0f, if (spec.isTransparent) 0f else 1f)
                GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
                drawBase()
                val retouch = spec.retouch?.takeIf { it.isActive }
                if (retouch != null) {
                    val retouchInputs = retouchPass.prepare(passes.textures[current], frame, retouch, spec.transform)
                    passes.focus(1 - current)
                    retouchPass.draw(passes.textures[current], retouchInputs, retouch)
                    current = 1 - current
                }
                if (inputs != null && cutout != null && !transparent) {
                    val behind = behindOf(cutout, inputs, passes.textures[current], frame)
                    passes.focus(1 - current)
                    cutoutPass.composite(passes.textures[current], inputs.mask.id, inputs.maskAffine, cutout.feather, cutout.edge, behind)
                    current = 1 - current
                }
                if (!spec.perspective.isNone) {
                    passes.focus(1 - current)
                    drawPerspective(passes.textures[current], spec.perspective)
                    current = 1 - current
                }
                for (effect in spec.effects) {
                    if (effect.intensity <= 0f) continue
                    passes.focus(1 - current)
                    effectProgram(effect.kind).draw(passes.textures[current], frame, frame, effect.intensity, timeUs = 0L)
                    current = 1 - current
                }
            } finally {
                target.restore()
            }
            val quad = FloatArray(8) { i -> if (i % 2 == 0) ndcX(GradeGlProgram.FULL_FRAME[i], view) else ndcY(GradeGlProgram.FULL_FRAME[i], view, topRowFirst) }
            val blending = GLES20.glIsEnabled(GLES20.GL_BLEND)
            GLES20.glEnable(GLES20.GL_BLEND)
            GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            try {
                if (transparent && cutout != null) {
                    val homography = if (spec.perspective.isNone) CutoutPass.IDENTITY_HOMOGRAPHY else PerspectiveWarp.squareToQuad(PerspectiveWarp.sourceQuad(spec.perspective))
                    cutoutPass.drawAlpha(passes.textures[current], quad, inputs!!.mask.id, inputs.maskAffine, homography, cutout.feather, cutout.edge)
                } else {
                    drawLayer(Texture(passes.textures[current], frame, frame, mipmapped = false), quad, GradeGlProgram.MEDIA3_CORNERS, opacity = 1f)
                }
            } finally {
                if (!blending) GLES20.glDisable(GLES20.GL_BLEND)
            }
        } finally {
            if (forFile) inputs?.delete()
        }
    }

    /** What shows behind the subject: its colour, the background photo covering the frame (black when it cannot be read), or the photo in [photoTexture] blurred. */
    private fun behindOf(cutout: CutoutSpec, inputs: CutoutInputs, photoTexture: Int, frame: PixelSize): CutoutPass.Behind =
        when (val background = cutout.background) {
            is CutoutBackground.Colour -> CutoutPass.Behind.Colour(background.argb)
            is CutoutBackground.Photo -> inputs.background?.let { CutoutPass.Behind.Picture(it.texture.id, it.affine) } ?: CutoutPass.Behind.Colour(OPAQUE_BLACK)
            is CutoutBackground.Blur -> {
                val radius = CutoutPass.blurRadius(background.amount, frame)
                val blurred = if (radius < MIN_BLUR_PX) photoTexture else cutoutPass.blur(photoTexture, frame, radius)
                CutoutPass.Behind.Picture(blurred, CutoutPass.PASS_AFFINE)
            }
            CutoutBackground.None -> CutoutPass.Behind.Colour(OPAQUE_BLACK)
        }

    /**
     * The cut-out's mask (null when it cannot be read: the photo is then drawn whole) and its
     * background photo, as textures: a screen's from the cache, a file's read at the detail [frame]
     * needs and deleted by [CutoutInputs.delete].
     */
    private fun cutoutInputs(cutout: CutoutSpec, spec: PhotoSpec, frame: PixelSize, forFile: Boolean): CutoutInputs? {
        val maskImage = PhotoImage(cutout.maskUri, 0, PixelSize(0, 0))
        val mask = (if (forFile) wholeTextureForFile(maskImage, maxTextureSize) else cachedTexture(maskImage, min(PREVIEW_MAX_SIDE, maxTextureSize))) ?: return null
        val backgroundImage = cutout.backgroundImage?.takeIf { cutout.background is CutoutBackground.Photo }
        val background = backgroundImage?.let { image ->
            val stored = storedSize(image.uri) ?: return@let null
            val picture = image.copy(storedSize = stored)
            val frameAspect = frame.width.toFloat() / frame.height
            val texture = if (forFile) {
                val crop = CutoutPass.coverCrop(PhotoGeometry.uprightAspect(picture), frameAspect)
                val shown = PixelSize(
                    max(1, (frame.width / (crop.right - crop.left)).roundToInt()),
                    max(1, (frame.height / (crop.bottom - crop.top)).roundToInt()),
                )
                val sample = max(PhotoGeometry.regionSampleSize(Rect(0, 0, stored.width, stored.height), shown), PhotoGeometry.previewSampleSize(stored, maxTextureSize))
                decoder.decode(picture.uri, sample)?.let { upload(it, stored) }
            } else {
                cachedTexture(picture, min(PREVIEW_PASS_MAX_SIDE, maxTextureSize))
            } ?: return@let null
            CutoutBackgroundTexture(texture, CutoutPass.coverAffine(picture, frameAspect))
        }
        return CutoutInputs(mask, CutoutPass.maskAffine(spec.transform), background, owned = forFile)
    }

    /** [image] whole, as large as [maxSide] allows, for one file; null when it cannot be read. */
    private fun wholeTextureForFile(image: PhotoImage, maxSide: Int): Texture? {
        val stored = storedSize(image.uri) ?: return null
        val bitmap = decoder.decode(image.uri, PhotoGeometry.previewSampleSize(stored, maxSide)) ?: return null
        return upload(bitmap, stored)
    }

    /** The checkerboard over the frame's place on a screen of [output] pixels showing [view] of it. */
    private fun drawCheckerboard(view: RectF, output: PixelSize) {
        val quad = FloatArray(8) { i -> if (i % 2 == 0) ndcX(GradeGlProgram.FULL_FRAME[i], view) else ndcY(GradeGlProgram.FULL_FRAME[i], view, topRowFirst = false) }
        val tile = PixelSize(2, 2)
        drawLayer(Texture(checkerboard.texture(), tile, tile, mipmapped = false), quad, checkerboard.sourceCorners(quad, output), opacity = 1f)
    }

    /** Draws the upright frame in [inputTexId] into the whole viewport, each point reading the picture through the warp. */
    private fun drawPerspective(inputTexId: Int, perspective: Perspective) {
        val program = perspectiveProgram ?: GlProgram(context, LAYER_VERTEX_SHADER, PERSPECTIVE_FRAGMENT_SHADER).also { perspectiveProgram = it }
        val homography = PerspectiveWarp.squareToQuad(PerspectiveWarp.sourceQuad(perspective))
        program.use()
        program.setSamplerTexIdUniform("uSource", inputTexId, 0)
        program.setFloatsUniform("uRow0", homography.copyOfRange(0, 3))
        program.setFloatsUniform("uRow1", homography.copyOfRange(3, 6))
        program.setFloatsUniform("uRow2", homography.copyOfRange(6, 9))
        // Each corner of the viewport carries its frame point, top-left first, with y down.
        program.setBufferAttribute("aFramePosition", GradeGlProgram.FULL_QUAD, 2)
        program.setBufferAttribute("aSourceCoord", GradeGlProgram.FULL_FRAME, 2)
        program.bindAttributesAndUniforms()
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GlUtil.checkGlError()
    }

    private fun effectProgram(kind: EffectKind): EffectProgram = effectPrograms.getOrPut(kind) { EffectProgram(context, kind) }

    /** Two frame-sized textures of [size], kept while the size stays. */
    private fun passesOf(size: PixelSize): Passes {
        passes?.let { if (it.size == size) return it }
        dropPasses()
        return Passes(size).also { passes = it }
    }

    private fun dropPasses() {
        passes?.delete()
        passes = null
    }

    /**
     * The whole frame, [cropped] in shape, at the detail a screen of [output] pixels showing [view]
     * of it draws, up to [PREVIEW_PASS_MAX_SIDE] pixels a side and the GPU's limit.
     */
    private fun frameAtDetail(cropped: PixelSize, output: PixelSize, view: RectF): PixelSize {
        val across = output.width / view.width()
        val wanted = PixelSize(max(1, across.roundToInt()), max(1, (across * cropped.height / cropped.width).roundToInt()))
        val cap = min(PREVIEW_PASS_MAX_SIDE, maxTextureSize)
        return if (max(wanted.width, wanted.height) <= cap) wanted else PhotoGeometry.withLongSide(cropped, cap)
    }

    /**
     * Draws [photoTexts] in order as image layers are drawn: each made for a [frame]-pixel frame at
     * its scale, shown at it, centred at its placement, turned and at its opacity.
     */
    private fun drawTexts(photoTexts: List<PhotoText>, frame: PixelSize, view: RectF, topRowFirst: Boolean, forFile: Boolean) {
        val shown = Collections.newSetFromMap(IdentityHashMap<Bitmap, Boolean>())
        if (photoTexts.isNotEmpty()) {
            GLES20.glEnable(GLES20.GL_BLEND)
            GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            try {
                for (text in photoTexts) {
                    val drawn = texts.render(text.text, text.style, frame.width, frame.height, text.placement.scale, visibleGraphemes = null, straight = false) ?: continue
                    val texture = if (forFile) textureOf(drawn.bitmap) else textTextures.getOrPut(drawn.bitmap) { textureOf(drawn.bitmap) }
                    try {
                        val corners = PhotoGeometry.textFrameCorners(text.placement, frame, drawn.bitmap.width, drawn.bitmap.height, drawn.scale)
                        val quad = FloatArray(8) { i -> if (i % 2 == 0) ndcX(corners[i], view) else ndcY(corners[i], view, topRowFirst) }
                        drawLayer(texture, quad, GradeGlProgram.FULL_FRAME, text.placement.opacity)
                    } finally {
                        if (forFile) texture.delete()
                    }
                    shown += drawn.bitmap
                }
            } finally {
                GLES20.glDisable(GLES20.GL_BLEND)
            }
        }
        if (!forFile) {
            val iterator = textTextures.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                if (entry.key !in shown) {
                    entry.value.delete()
                    iterator.remove()
                }
            }
        }
    }

    /** [bitmap] on the GPU, as it is: drawn texts are kept by the text renderer, so it is not recycled. */
    private fun textureOf(bitmap: Bitmap): Texture {
        val size = PixelSize(bitmap.width, bitmap.height)
        return Texture(GlUtil.createTexture(bitmap), size, size, mipmapped = false)
    }

    /**
     * Fills the [border]'s four bands of a frame shaped like [frame], at [view] of an [output]-pixel
     * target, in its colour (opaque), inside any scissor box already set.
     */
    private fun drawBorder(border: PhotoBorder, frame: PixelSize, view: RectF, output: PixelSize, topRowFirst: Boolean) {
        val bands = PhotoGeometry.borderBands(border.width, frame)
        if (bands.isEmpty()) return
        val target = GlState.current()
        try {
            GLES20.glEnable(GLES20.GL_SCISSOR_TEST)
            val argb = border.colorArgb
            GLES20.glClearColor(Color.red(argb) / 255f, Color.green(argb) / 255f, Color.blue(argb) / 255f, 1f)
            for (band in bands) {
                var left = ((band.left - view.left) / view.width() * output.width).roundToInt()
                var right = ((band.right - view.left) / view.width() * output.width).roundToInt()
                val top = (band.top - view.top) / view.height()
                val bottom = (band.bottom - view.top) / view.height()
                // Window rows count up from the bottom.
                var low = (if (topRowFirst) top * output.height else (1f - bottom) * output.height).roundToInt()
                var high = (if (topRowFirst) bottom * output.height else (1f - top) * output.height).roundToInt()
                left = left.coerceIn(0, output.width)
                right = right.coerceIn(0, output.width)
                low = low.coerceIn(0, output.height)
                high = high.coerceIn(0, output.height)
                if (target.scissorEnabled) {
                    val box = target.scissorBox
                    left = max(left, box[0])
                    right = min(right, box[0] + box[2])
                    low = max(low, box[1])
                    high = min(high, box[1] + box[3])
                }
                if (right <= left || high <= low) continue
                GLES20.glScissor(left, low, right - left, high - low)
                GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            }
        } finally {
            target.restore()
        }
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

    /** A cut-out's background photo on the GPU, and how the frame reads it to be covered. */
    private class CutoutBackgroundTexture(val texture: Texture, val affine: CutoutPass.Affine)

    /** A cut-out's pictures for one draw; [owned] ones were read for a file and are deleted after it. */
    private class CutoutInputs(val mask: Texture, val maskAffine: CutoutPass.Affine, val background: CutoutBackgroundTexture?, private val owned: Boolean) {
        fun delete() {
            if (!owned) return
            mask.delete()
            background?.texture?.delete()
        }
    }

    /** Two RGBA textures of [size] with a framebuffer each, for passes to draw from one into the other. */
    private class Passes(val size: PixelSize) {
        val textures = IntArray(2)
        private val framebuffers = IntArray(2)

        init {
            try {
                for (i in 0 until 2) {
                    textures[i] = GlUtil.createTexture(size.width, size.height, false)
                    framebuffers[i] = GlUtil.createFboForTexture(textures[i])
                }
            } catch (e: GlUtil.GlException) {
                delete()
                throw e
            }
        }

        /** Makes texture [index] the target, with the viewport over all of it. */
        fun focus(index: Int) = GlUtil.focusFramebufferUsingCurrentContext(framebuffers[index], size.width, size.height)

        fun delete() {
            for (i in 0 until 2) {
                if (framebuffers[i] != 0) runCatching { GlUtil.deleteFbo(framebuffers[i]) }
                if (textures[i] != 0) runCatching { GlUtil.deleteTexture(textures[i]) }
                framebuffers[i] = 0
                textures[i] = 0
            }
        }
    }

    /** The target's framebuffer, viewport, scissor, blending and clear colour, to put back after drawing elsewhere. */
    private class GlState private constructor(
        private val framebuffer: Int,
        private val viewport: IntArray,
        val scissorEnabled: Boolean,
        val scissorBox: IntArray,
        private val blend: Boolean,
        private val clearColor: FloatArray,
    ) {
        fun restore() {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, framebuffer)
            GLES20.glViewport(viewport[0], viewport[1], viewport[2], viewport[3])
            if (scissorEnabled) GLES20.glEnable(GLES20.GL_SCISSOR_TEST) else GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
            GLES20.glScissor(scissorBox[0], scissorBox[1], scissorBox[2], scissorBox[3])
            if (blend) GLES20.glEnable(GLES20.GL_BLEND) else GLES20.glDisable(GLES20.GL_BLEND)
            GLES20.glClearColor(clearColor[0], clearColor[1], clearColor[2], clearColor[3])
        }

        companion object {
            fun current(): GlState {
                val framebuffer = IntArray(1).also { GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, it, 0) }[0]
                val viewport = IntArray(4).also { GLES20.glGetIntegerv(GLES20.GL_VIEWPORT, it, 0) }
                val scissorBox = IntArray(4).also { GLES20.glGetIntegerv(GLES20.GL_SCISSOR_BOX, it, 0) }
                val clearColor = FloatArray(4).also { GLES20.glGetFloatv(GLES20.GL_COLOR_CLEAR_VALUE, it, 0) }
                return GlState(
                    framebuffer,
                    viewport,
                    GLES20.glIsEnabled(GLES20.GL_SCISSOR_TEST),
                    scissorBox,
                    GLES20.glIsEnabled(GLES20.GL_BLEND),
                    clearColor,
                )
            }
        }
    }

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

        /** The longest side a screen draws a photo's whole frame at for its cut-out, retouching, perspective and effects. */
        const val PREVIEW_PASS_MAX_SIDE = 2048

        /** The longest side a photo with a cut-out, retouching, perspective or effects is saved at: its passes hold two frame-sized textures. */
        const val PASS_MAX_SIDE = 4096

        private const val MAX_CACHED_TEXTURES = 24

        /** The side of a checkerboard square behind see-through parts, in dp. */
        private const val CHECKER_SQUARE_DP = 16f

        /** A blur reaching less than this, in pixels, shows the photo as it is. */
        private const val MIN_BLUR_PX = 0.5f

        private const val OPAQUE_BLACK = 0xFF000000L
        private const val LAYER_VERTEX_SHADER = "shaders/frameflow_layer.vert"
        private const val LAYER_FRAGMENT_SHADER = "shaders/frameflow_layer.frag"
        private const val PERSPECTIVE_FRAGMENT_SHADER = "shaders/frameflow_perspective.frag"
    }
}
