package com.frameflow.studio.core.media.art

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.core.graphics.withClip
import androidx.core.graphics.withTranslation
import com.frameflow.studio.core.model.OwnedMedia

/**
 * The thirty stickers: flat illustrations drawn from paths, each with a white die-cut edge, the
 * same every time. A sticker and its edge stay inside an 8 % margin of its square.
 */
enum class StickerArt(val id: String) {
    HEART("heart"),
    STAR("star"),
    SPARKLE("sparkle"),
    ARROW("arrow"),
    SPEECH("speech"),
    THOUGHT("thought"),
    BADGE("badge"),
    PARTY_HAT("party-hat"),
    BALLOONS("balloons"),
    CROWN("crown"),
    FLAME("flame"),
    MUSIC_NOTE("music-note"),
    CAMERA("camera"),
    PLANE("plane"),
    MAP_PIN("map-pin"),
    SUN("sun"),
    MOON("moon"),
    CLOUD("cloud"),
    RAINBOW("rainbow"),
    TROPHY("trophy"),
    GIFT("gift"),
    CAKE("cake"),
    LIGHTNING("lightning"),
    CLAPPER("clapper"),
    SMILE("smile"),
    CONFETTI("confetti"),
    BURST("burst"),
    FLOWER("flower"),
    GEM("gem"),
    CHECK("check"),
    ;

    val uri: String get() = OwnedMedia.stickerUri(id)

    /** Draws the sticker on a transparent [size] × [size] square at the canvas origin. */
    fun draw(canvas: Canvas, size: Float) {
        val painter = StickerPainter()
        StickerDrawings.compose(this, painter)
        painter.render(canvas, size)
    }

    companion object {
        fun byId(id: String): StickerArt? = entries.firstOrNull { it.id == id }
    }
}

/** The stickers' few colours. */
internal object StickerColors {
    const val INK = 0xFF1E1D26.toInt()
    const val WHITE = 0xFFFFFFFF.toInt()
    const val RED = 0xFFFF4D5E.toInt()
    const val ORANGE = 0xFFFF9636.toInt()
    const val YELLOW = 0xFFFFD23F.toInt()
    const val GREEN = 0xFF2EC27E.toInt()
    const val BLUE = 0xFF3D7BFF.toInt()
    const val SKY = 0xFF8ED6FF.toInt()
    const val PURPLE = 0xFF9B5CF6.toInt()
    const val PINK = 0xFFFF8FC7.toInt()

    /** A soft white highlight. */
    const val SHINE = 0x8CFFFFFF.toInt()
}

/**
 * Collects a sticker's parts, laid out in a 100 × 100 design square, then draws them: first the
 * white die-cut edge under every part of the outline, then every part and detail in order.
 */
internal class StickerPainter {
    private sealed interface Item

    private class Part(
        val path: Path,
        val argb: Int,
        val lineWidth: Float,
        val cap: Paint.Cap,
        val soften: Float,
        val outline: Int?,
    ) : Item {
        /** How far the part reaches past its path, counted on both sides. */
        val reach: Float get() = lineWidth + soften + if (outline != null) OUTLINE else 0f

        fun draw(canvas: Canvas) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = argb
                strokeJoin = Paint.Join.ROUND
                strokeCap = cap
            }
            if (lineWidth > 0f) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = lineWidth
                canvas.drawPath(path, paint)
                return
            }
            paint.style = if (soften > 0f) Paint.Style.FILL_AND_STROKE else Paint.Style.FILL
            paint.strokeWidth = soften
            canvas.drawPath(path, paint)
            if (outline != null) {
                paint.style = Paint.Style.STROKE
                paint.color = outline
                paint.strokeWidth = OUTLINE
                canvas.drawPath(path, paint)
            }
        }
    }

    private class Detail(val draw: (Canvas, Paint) -> Unit) : Item

    private val items = mutableListOf<Item>()

    /** A filled part of the outline; [soften] rounds its corners, [outline] rings it in a colour. */
    fun fill(path: Path, argb: Int, soften: Float = 0f, outline: Int? = null) {
        items += Part(path, argb, lineWidth = 0f, Paint.Cap.ROUND, soften, outline)
    }

    /** A line that is part of the outline. */
    fun line(path: Path, argb: Int, width: Float, cap: Paint.Cap = Paint.Cap.ROUND) {
        items += Part(path, argb, width, cap, soften = 0f, outline = null)
    }

    /** A filled detail inside the outline, with no edge of its own. */
    fun decor(path: Path, argb: Int) {
        items += Detail { canvas, paint ->
            paint.color = argb
            canvas.drawPath(path, paint)
        }
    }

    /** A line inside the outline, with no edge of its own. */
    fun decorLine(path: Path, argb: Int, width: Float) {
        items += Detail { canvas, paint ->
            paint.color = argb
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = width
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeJoin = Paint.Join.ROUND
            canvas.drawPath(path, paint)
        }
    }

    /** A soft white highlight. */
    fun shine(path: Path, width: Float = 4f) = decorLine(path, StickerColors.SHINE, width)

    /** Details drawn by [draw], kept inside [clip]. */
    fun clipped(clip: Path, draw: (Canvas, Paint) -> Unit) {
        items += Detail { canvas, paint ->
            canvas.withClip(clip) { draw(this, paint) }
        }
    }

    fun render(canvas: Canvas, size: Float) {
        val inset = size * MARGIN
        val unit = (size - 2 * inset) / DESIGN
        val edge = size * EDGE / unit
        canvas.withTranslation(inset, inset) {
            scale(unit, unit)
            val backing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = StickerColors.WHITE
                strokeJoin = Paint.Join.ROUND
                strokeCap = Paint.Cap.ROUND
            }
            items.filterIsInstance<Part>().forEach { part ->
                backing.style = if (part.lineWidth > 0f) Paint.Style.STROKE else Paint.Style.FILL_AND_STROKE
                backing.strokeWidth = part.reach + 2 * edge
                drawPath(part.path, backing)
            }
            items.forEach { item ->
                when (item) {
                    is Part -> item.draw(this)
                    is Detail -> item.draw(this, Paint(Paint.ANTI_ALIAS_FLAG))
                }
            }
        }
    }

    private companion object {
        /** The design square's side. */
        const val DESIGN = 100f

        /** The drawing sits inside this share of the square; its edge reaches 3 % further, to 8 %. */
        const val MARGIN = 0.11f

        /** The die-cut edge's width, as a share of the square. */
        const val EDGE = 0.03f

        /** An outline's width, in design units. */
        const val OUTLINE = 4.5f
    }
}
