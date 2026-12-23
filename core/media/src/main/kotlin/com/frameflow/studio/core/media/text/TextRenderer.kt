package com.frameflow.studio.core.media.text

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.icu.text.BreakIterator
import android.os.Build
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.CharacterStyle
import android.util.LruCache
import androidx.core.graphics.createBitmap
import com.frameflow.studio.core.model.TextAlignment
import com.frameflow.studio.core.model.TextStyle
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * A drawn text. For the video overlay [bitmap] holds straight (unpremultiplied) colours, as Media3's
 * overlay shader mixes them, so it is for the GPU only and never drawn on a Canvas; drawn for a
 * Canvas it holds Android's usual premultiplied ones. [scale] is the scale it was drawn at: lower
 * than asked when that would have made it too large. [blockHeight] is the height in pixels of its
 * lines and their background, without the room left around them for a shadow or an outline. The
 * text's centre is the bitmap's centre.
 */
class RenderedText(val bitmap: Bitmap, val scale: Float, val blockHeight: Int)

/**
 * Draws texts into bitmaps for the overlay, the same way for the preview and the export. Sizes are
 * fractions of the frame's shorter side; lines wrap at 90% of its width. Each pass of a drawing
 * (background, shadow, outline, fill) leaves a typewriter's hidden letters clear, so the lines
 * never move as it types. Drawings are kept in a cache of [MAX_CACHE_BYTES]; it may be used from
 * any thread, as overlays draw on GL threads.
 */
@Singleton
class TextRenderer @Inject constructor(private val fonts: FontSource) {
    private val cache = object : LruCache<Key, RenderedText>(MAX_CACHE_BYTES) {
        override fun sizeOf(key: Key, value: RenderedText): Int = value.bitmap.allocationByteCount
    }

    /**
     * [text] in [style] for a [frameWidth] × [frameHeight] frame, drawn at [scale]. With
     * [visibleGraphemes], only that many of its first graphemes are shown. [straight] colours are
     * for the overlay; without them it is for a Canvas, such as the editor's stage. Null for blank text.
     */
    fun render(
        text: String,
        style: TextStyle,
        frameWidth: Int,
        frameHeight: Int,
        scale: Float,
        visibleGraphemes: Int?,
        straight: Boolean = true,
    ): RenderedText? {
        if (text.isBlank() || frameWidth <= 0 || frameHeight <= 0 || !(scale > 0f)) return null
        val typeface = Typeface.create(fonts.typefaceOrSans(style.fontId), styleOf(style))
        val key = Key(text, style, frameWidth, frameHeight, scale, visibleGraphemes, typeface, straight)
        cache.get(key)?.let { return it }
        val drawn = draw(text, style, typeface, frameWidth, frameHeight, scale, visibleGraphemes, straight) ?: return null
        cache.put(key, drawn)
        return drawn
    }

    /** Loads the fonts of [fontIds], so drawing them never waits for a file. */
    suspend fun warm(fontIds: Collection<String>) = fonts.warm(fontIds)

    private fun draw(
        text: String,
        style: TextStyle,
        typeface: Typeface,
        frameWidth: Int,
        frameHeight: Int,
        askedScale: Float,
        visibleGraphemes: Int?,
        straight: Boolean,
    ): RenderedText? {
        val shown: CharSequence = hiddenFrom(text, visibleGraphemes)?.let { from ->
            SpannableString(text).apply { setSpan(HiddenSpan, from, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
        } ?: text
        var scale = askedScale
        repeat(MAX_ATTEMPTS) {
            val sizePx = style.size * min(frameWidth, frameHeight) * scale
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                textSize = sizePx
                this.typeface = typeface
                letterSpacing = style.letterSpacing
            }
            val wrapPx = max(1, (WRAP * frameWidth * scale).toInt())
            val measured = layout(shown, paint, wrapPx, style)
            val widestPx = (0 until measured.lineCount).maxOf { measured.getLineWidth(it) }
            // Laid out again at its widest line, for a tight bitmap; simple breaking keeps the lines.
            val layout = layout(shown, paint, min(wrapPx, ceil(widestPx).toInt() + 1), style)
            val margin = marginPx(style, sizePx)
            val width = layout.width + 2 * margin
            val height = layout.height + 2 * margin
            val fit = min(MAX_SIDE.toFloat() / max(width, height), sqrt(MAX_PIXELS.toFloat() / (width.toLong() * height)))
            if (fit >= 1f) return paint(layout, paint, style, sizePx, margin, scale, straight)
            scale *= fit * SHRINK
        }
        return null
    }

    private fun paint(layout: StaticLayout, paint: TextPaint, style: TextStyle, sizePx: Float, margin: Int, scale: Float, straight: Boolean): RenderedText {
        val bitmap = createBitmap(layout.width + 2 * margin, layout.height + 2 * margin)
        val canvas = Canvas(bitmap)
        val paddingPx = if (shows(style.backgroundArgb)) style.backgroundPadding * sizePx else 0f
        if (shows(style.backgroundArgb)) {
            val radiusPx = style.backgroundRadius * sizePx
            canvas.drawRoundRect(
                margin - paddingPx,
                margin - paddingPx,
                margin + layout.width + paddingPx,
                margin + layout.height + paddingPx,
                radiusPx,
                radiusPx,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = style.backgroundArgb },
            )
        }
        val outlinePx = if (shows(style.outlineArgb)) 2 * style.outlineWidth * sizePx else 0f
        if (shows(style.shadowArgb) && (style.shadowBlur > 0f || style.shadowDistance > 0f)) {
            drawShadow(canvas, bitmap, layout, paint, style, sizePx, outlinePx, margin)
        }
        canvas.translate(margin.toFloat(), margin.toFloat())
        if (outlinePx > 0f) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = outlinePx
            paint.strokeJoin = Paint.Join.ROUND
            paint.strokeCap = Paint.Cap.ROUND
            paint.color = style.outlineArgb
            layout.draw(canvas)
        }
        paint.style = Paint.Style.FILL
        paint.color = style.colorArgb
        layout.draw(canvas)
        if (straight) straighten(bitmap)
        return RenderedText(bitmap, scale, blockHeight = (layout.height + 2 * paddingPx).roundToInt())
    }

    /**
     * The shadow: the letters' shape with their outline, blurred, in the shadow's colour, moved
     * down. Drawn from the shape's alpha alone, so emoji cast a shadow and not a blurred copy.
     */
    private fun drawShadow(
        canvas: Canvas,
        bitmap: Bitmap,
        layout: StaticLayout,
        paint: TextPaint,
        style: TextStyle,
        sizePx: Float,
        outlinePx: Float,
        margin: Int,
    ) {
        val shape = createBitmap(bitmap.width, bitmap.height)
        val shapeCanvas = Canvas(shape).apply { translate(margin.toFloat(), margin.toFloat()) }
        paint.color = Color.BLACK
        paint.style = if (outlinePx > 0f) Paint.Style.FILL_AND_STROKE else Paint.Style.FILL
        paint.strokeWidth = outlinePx
        paint.strokeJoin = Paint.Join.ROUND
        layout.draw(shapeCanvas)
        val blurPx = style.shadowBlur * sizePx
        val offset = IntArray(2)
        val mask = if (blurPx > 0f) {
            shape.extractAlpha(Paint().apply { maskFilter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL) }, offset)
        } else {
            shape.extractAlpha()
        }
        shape.recycle()
        canvas.drawBitmap(mask, offset[0].toFloat(), offset[1] + style.shadowDistance * sizePx, Paint().apply { color = style.shadowArgb })
        mask.recycle()
    }

    /** Room on every side for the background's padding, the outline and the shadow's blur and distance. */
    private fun marginPx(style: TextStyle, sizePx: Float): Int {
        val padding = if (shows(style.backgroundArgb)) style.backgroundPadding else 0f
        val outline = if (shows(style.outlineArgb)) style.outlineWidth else 0f
        // A blur reaches about 1.75 times its radius.
        val shadow = if (shows(style.shadowArgb)) outline + style.shadowDistance + BLUR_REACH * style.shadowBlur else 0f
        return ceil(maxOf(padding, outline, shadow) * sizePx + SLACK * sizePx).toInt() + SLACK_PX
    }

    // Layout.BREAK_STRATEGY_SIMPLE is LineBreaker.BREAK_STRATEGY_SIMPLE (0); lint knows only the
    // latter, which needs API 29.
    @SuppressLint("WrongConstant")
    private fun layout(text: CharSequence, paint: TextPaint, widthPx: Int, style: TextStyle): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, widthPx)
            .setAlignment(
                when (style.align) {
                    TextAlignment.START -> Layout.Alignment.ALIGN_NORMAL
                    TextAlignment.CENTER -> Layout.Alignment.ALIGN_CENTER
                    TextAlignment.END -> Layout.Alignment.ALIGN_OPPOSITE
                },
            )
            .setLineSpacing(0f, 1f + style.lineSpacing)
            .setIncludePad(true)
            .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
            .apply { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) setUseLineSpacingFromFallbacks(true) }
            .build()

    /** Turns [bitmap]'s colours straight, with the colours of edges bled into the clear pixels beside them. */
    private fun straighten(bitmap: Bitmap) {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        // getPixels gives straight colours whatever the bitmap holds.
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        StraightAlpha.bleed(pixels, width, height)
        bitmap.isPremultiplied = false
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
    }

    /** Where the hidden part of [text] starts when [visibleGraphemes] are shown; null when it all shows. */
    private fun hiddenFrom(text: String, visibleGraphemes: Int?): Int? {
        if (visibleGraphemes == null) return null
        if (visibleGraphemes <= 0) return 0
        val graphemes = BreakIterator.getCharacterInstance().apply { setText(text) }
        var end = 0
        repeat(visibleGraphemes) {
            val next = graphemes.next()
            if (next == BreakIterator.DONE) return null
            end = next
        }
        return end.takeIf { it < text.length }
    }

    private fun styleOf(style: TextStyle): Int = when {
        style.bold && style.italic -> Typeface.BOLD_ITALIC
        style.bold -> Typeface.BOLD
        style.italic -> Typeface.ITALIC
        else -> Typeface.NORMAL
    }

    private fun shows(argb: Int): Boolean = argb ushr 24 != 0

    /** Everything a drawing depends on; the typeface too, so a font loaded or removed is drawn anew. */
    private data class Key(
        val text: String,
        val style: TextStyle,
        val frameWidth: Int,
        val frameHeight: Int,
        val scale: Float,
        val visibleGraphemes: Int?,
        val typeface: Typeface,
        val straight: Boolean,
    )

    /** Letters a typewriter has not reached: clear in every pass, still laid out. */
    private object HiddenSpan : CharacterStyle() {
        override fun updateDrawState(tp: TextPaint) {
            tp.color = Color.TRANSPARENT
            tp.clearShadowLayer()
        }
    }

    companion object {
        /** The longest side of a text bitmap; larger texts are drawn smaller and scaled up. */
        const val MAX_SIDE = 4096

        /** The most pixels in a text bitmap (16 MB), so each fits the cache. */
        const val MAX_PIXELS = 4_194_304L

        /** The cache of drawn texts. */
        const val MAX_CACHE_BYTES = 24 * 1024 * 1024

        private const val WRAP = 0.9f
        private const val BLUR_REACH = 1.75f
        private const val SLACK = 0.15f
        private const val SLACK_PX = 2
        private const val MAX_ATTEMPTS = 4
        private const val SHRINK = 0.98f
    }
}
