package com.frameflow.studio.core.media.art

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.frameflow.studio.core.model.ShapeKind
import com.frameflow.studio.core.model.ShapeSpec
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * The app's pictures, drawn from fixed measures. Every measure is a share of the picture's size,
 * so a small preview looks like the full picture.
 */

/** Shapes on a transparent square: inset 8 %, outlines 6 % wide inside the same margin. */
internal object ShapeArt {
    private const val INSET = 0.08f
    private const val STROKE = 0.06f
    private const val THIN_LINE = 0.02f
    private const val ROUNDING = 0.18f
    private const val STAR_INNER = 0.45f

    fun draw(canvas: Canvas, spec: ShapeSpec, size: Int) {
        val side = size.toFloat()
        val stroke = side * STROKE
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = spec.argb
            style = if (spec.filled) Paint.Style.FILL else Paint.Style.STROKE
            strokeWidth = stroke
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
        }
        val inset = side * INSET + if (spec.filled) 0f else stroke / 2
        val box = RectF(inset, inset, side - inset, side - inset)
        when (spec.kind) {
            ShapeKind.RECT -> canvas.drawRect(box, paint)
            ShapeKind.ROUNDED -> {
                val radius = (side - 2 * side * INSET) * ROUNDING
                canvas.drawRoundRect(box, radius, radius, paint)
            }
            ShapeKind.CIRCLE -> canvas.drawOval(box, paint)
            ShapeKind.TRIANGLE -> canvas.drawPath(
                Path().apply {
                    moveTo(box.centerX(), box.top)
                    lineTo(box.right, box.bottom)
                    lineTo(box.left, box.bottom)
                    close()
                },
                paint,
            )
            ShapeKind.STAR -> canvas.drawPath(star().fittedTo(box), paint)
            ShapeKind.HEART -> canvas.drawPath(heart().fittedTo(box), paint)
            ShapeKind.ARROW -> canvas.drawPath(arrow().fittedTo(box), paint)
            ShapeKind.LINE -> {
                // Both ways a line through the middle: bold when filled, thin when outlined.
                val width = side * if (spec.filled) STROKE else THIN_LINE
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = width
                val ends = side * INSET + width / 2
                canvas.drawLine(ends, side / 2, side - ends, side / 2, paint)
            }
        }
    }

    /** A five-point star, point up, its inner points at [STAR_INNER] of its radius. */
    private fun star(): Path = Path().apply {
        for (point in 0 until 10) {
            val radius = if (point % 2 == 0) 1f else STAR_INNER
            val angle = Math.toRadians(-90.0 + point * 36.0)
            val x = (radius * cos(angle)).toFloat()
            val y = (radius * sin(angle)).toFloat()
            if (point == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }

    /**
     * A heart, its point at the bottom. Its control points stay inside the outline's own bounds,
     * because a path's bounds count its control points and the heart is fitted by its bounds.
     */
    private fun heart(): Path = Path().apply {
        moveTo(0.5f, 0.94f)
        cubicTo(0.2f, 0.74f, 0.02f, 0.56f, 0.02f, 0.34f)
        cubicTo(0.02f, 0.16f, 0.15f, 0.04f, 0.29f, 0.04f)
        cubicTo(0.39f, 0.04f, 0.46f, 0.1f, 0.5f, 0.19f)
        cubicTo(0.54f, 0.1f, 0.61f, 0.04f, 0.71f, 0.04f)
        cubicTo(0.85f, 0.04f, 0.98f, 0.16f, 0.98f, 0.34f)
        cubicTo(0.98f, 0.56f, 0.8f, 0.74f, 0.5f, 0.94f)
        close()
    }

    /** An arrow pointing right: a shaft and a head. */
    private fun arrow(): Path = Path().apply {
        moveTo(0f, 0.36f)
        lineTo(0.56f, 0.36f)
        lineTo(0.56f, 0.12f)
        lineTo(1f, 0.5f)
        lineTo(0.56f, 0.88f)
        lineTo(0.56f, 0.64f)
        lineTo(0f, 0.64f)
        close()
    }

    /** [this] scaled to fit [box], keeping its shape, and centred in it. */
    private fun Path.fittedTo(box: RectF): Path {
        val bounds = RectF().also { computeBounds(it, true) }
        val scale = min(box.width() / bounds.width(), box.height() / bounds.height())
        val matrix = Matrix().apply {
            postTranslate(-bounds.centerX(), -bounds.centerY())
            postScale(scale, scale)
            postTranslate(box.centerX(), box.centerY())
        }
        return Path(this).apply { transform(matrix) }
    }
}

/** Background cards: a solid colour, or a gradient from top to bottom. */
internal object BackdropArt {
    fun draw(canvas: Canvas, backdrop: Backdrop, width: Int, height: Int) {
        if (!backdrop.isGradient) {
            canvas.drawColor(backdrop.topArgb)
            return
        }
        val paint = Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, height.toFloat(), backdrop.topArgb, backdrop.bottomArgb, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    }
}

/** Frames over the whole picture. Measures are shares of the picture's short side. */
internal object FrameDrawing {
    private const val PAPER = 0xFFF8F7F3.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val BLACK = 0xFF000000.toInt()

    fun draw(canvas: Canvas, frame: FrameArt, width: Int, height: Int) {
        val w = width.toFloat()
        val h = height.toFloat()
        val short = min(w, h)
        when (frame) {
            FrameArt.INSTANT -> {
                canvas.drawColor(PAPER)
                val side = 0.06f * short
                val clear = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
                canvas.drawRect(side, side, w - side, h - 0.20f * short, clear)
            }
            FrameArt.FILM -> film(canvas, w, h, short)
            FrameArt.VIGNETTE -> {
                val halfDiagonal = hypot(w, h) / 2
                val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(w / 2, h / 2, halfDiagonal, intArrayOf(0, 0, 0xE6000000.toInt()), floatArrayOf(0f, 0.7f, 1f), Shader.TileMode.CLAMP)
                }
                canvas.drawRect(0f, 0f, w, h, shade)
                val radius = 0.06f * short
                val corners = Path().apply {
                    addRoundRect(RectF(0f, 0f, w, h), radius, radius, Path.Direction.CW)
                    fillType = Path.FillType.INVERSE_WINDING
                }
                canvas.drawPath(corners, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = BLACK })
            }
            FrameArt.DOTS -> {
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = WHITE }
                val inset = 0.04f * short
                val radius = 0.006f * short
                val spacing = 0.03f * short
                dotsAlong(canvas, inset, inset, w - inset, inset, spacing, radius, paint)
                dotsAlong(canvas, inset, h - inset, w - inset, h - inset, spacing, radius, paint)
                dotsAlong(canvas, inset, inset, inset, h - inset, spacing, radius, paint)
                dotsAlong(canvas, w - inset, inset, w - inset, h - inset, spacing, radius, paint)
            }
            FrameArt.THIRDS -> {
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = WHITE
                    alpha = (0.6f * 255).roundToInt()
                    strokeWidth = max(1f, 0.003f * short)
                }
                for (third in 1..2) {
                    canvas.drawLine(w * third / 3, 0f, w * third / 3, h, paint)
                    canvas.drawLine(0f, h * third / 3, w, h * third / 3, paint)
                }
            }
            FrameArt.CORNERS -> {
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = WHITE
                    style = Paint.Style.STROKE
                    strokeWidth = 0.01f * short
                    strokeCap = Paint.Cap.SQUARE
                }
                val inset = 0.05f * short
                val arm = 0.10f * short
                for ((x, dx) in listOf(inset to 1f, w - inset to -1f)) for ((y, dy) in listOf(inset to 1f, h - inset to -1f)) {
                    canvas.drawPath(
                        Path().apply {
                            moveTo(x + dx * arm, y)
                            lineTo(x, y)
                            lineTo(x, y + dy * arm)
                        },
                        paint,
                    )
                }
            }
        }
    }

    private fun film(canvas: Canvas, w: Float, h: Float, short: Float) {
        val band = 0.09f * short
        val black = Paint().apply { color = BLACK }
        val hole = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = WHITE }
        val across = 0.45f * band
        val along = 0.6f * band
        val spacing = 1.4f * band
        val tall = h >= w
        val length = if (tall) h else w
        val count = (length / spacing).toInt().coerceAtLeast(1)
        val first = (length - (count - 1) * spacing) / 2
        for (edge in listOf(0f, (if (tall) w else h) - band)) {
            if (tall) canvas.drawRect(edge, 0f, edge + band, h, black) else canvas.drawRect(0f, edge, w, edge + band, black)
            val middle = edge + band / 2
            for (n in 0 until count) {
                val at = first + n * spacing
                val rect = if (tall) {
                    RectF(middle - across / 2, at - along / 2, middle + across / 2, at + along / 2)
                } else {
                    RectF(at - along / 2, middle - across / 2, at + along / 2, middle + across / 2)
                }
                canvas.drawRoundRect(rect, 0.15f * band, 0.15f * band, hole)
            }
        }
    }

    /** Dots from (x0, y0) to (x1, y1), about [spacing] apart, with one at each end. */
    private fun dotsAlong(canvas: Canvas, x0: Float, y0: Float, x1: Float, y1: Float, spacing: Float, radius: Float, paint: Paint) {
        val length = hypot(x1 - x0, y1 - y0)
        val steps = (length / spacing).roundToInt().coerceAtLeast(1)
        for (step in 0..steps) {
            val t = step.toFloat() / steps
            canvas.drawCircle(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, radius, paint)
        }
    }
}

/** Numbered placeholders a template plays before it is filled. */
internal object PlaceholderDrawing {
    fun draw(canvas: Canvas, slot: Int, width: Int, height: Int) {
        val w = width.toFloat()
        val h = height.toFloat()
        val short = min(w, h)
        val hue = ((slot * 47) % 360).toFloat()
        val background = Paint().apply {
            shader = LinearGradient(0f, 0f, w, h, hsv(hue, 0.45f, 0.55f), hsv(hue, 0.45f, 0.30f), Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, w, h, background)
        val number = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = Typeface.DEFAULT_BOLD
            textSize = 0.4f * short
            textAlign = Paint.Align.CENTER
        }
        val metrics = number.fontMetrics
        canvas.drawText(slot.toString(), w / 2, h / 2 - (metrics.ascent + metrics.descent) / 2, number)
        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            alpha = (0.6f * 255).roundToInt()
            style = Paint.Style.STROKE
            strokeWidth = max(1f, 0.006f * short)
        }
        val inset = 0.03f * short
        canvas.drawRoundRect(RectF(inset, inset, w - inset, h - inset), 0.04f * short, 0.04f * short, border)
    }

    /** An opaque colour from hue (degrees), saturation and value (0 to 1). */
    private fun hsv(hue: Float, saturation: Float, value: Float): Int {
        val chroma = value * saturation
        val sector = hue / 60f
        val x = chroma * (1 - kotlin.math.abs(sector % 2 - 1))
        val (r, g, b) = when (sector.toInt()) {
            0 -> Triple(chroma, x, 0f)
            1 -> Triple(x, chroma, 0f)
            2 -> Triple(0f, chroma, x)
            3 -> Triple(0f, x, chroma)
            4 -> Triple(x, 0f, chroma)
            else -> Triple(chroma, 0f, x)
        }
        val m = value - chroma
        fun channel(c: Float) = ((c + m) * 255).roundToInt().coerceIn(0, 255)
        return Color.argb(255, channel(r), channel(g), channel(b))
    }
}
