package com.frameflow.studio.core.media.art

import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.frameflow.studio.core.media.art.StickerColors.BLUE
import com.frameflow.studio.core.media.art.StickerColors.GREEN
import com.frameflow.studio.core.media.art.StickerColors.INK
import com.frameflow.studio.core.media.art.StickerColors.ORANGE
import com.frameflow.studio.core.media.art.StickerColors.PINK
import com.frameflow.studio.core.media.art.StickerColors.PURPLE
import com.frameflow.studio.core.media.art.StickerColors.RED
import com.frameflow.studio.core.media.art.StickerColors.SKY
import com.frameflow.studio.core.media.art.StickerColors.WHITE
import com.frameflow.studio.core.media.art.StickerColors.YELLOW
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** The thirty sticker drawings, each laid out in the 100 × 100 design square of [StickerPainter]. */
internal object StickerDrawings {
    fun compose(sticker: StickerArt, s: StickerPainter) = when (sticker) {
        StickerArt.HEART -> heart(s)
        StickerArt.STAR -> star(s)
        StickerArt.SPARKLE -> sparkle(s)
        StickerArt.ARROW -> arrow(s)
        StickerArt.SPEECH -> speech(s)
        StickerArt.THOUGHT -> thought(s)
        StickerArt.BADGE -> badge(s)
        StickerArt.PARTY_HAT -> partyHat(s)
        StickerArt.BALLOONS -> balloons(s)
        StickerArt.CROWN -> crown(s)
        StickerArt.FLAME -> flame(s)
        StickerArt.MUSIC_NOTE -> musicNote(s)
        StickerArt.CAMERA -> camera(s)
        StickerArt.PLANE -> plane(s)
        StickerArt.MAP_PIN -> mapPin(s)
        StickerArt.SUN -> sun(s)
        StickerArt.MOON -> moon(s)
        StickerArt.CLOUD -> cloud(s)
        StickerArt.RAINBOW -> rainbow(s)
        StickerArt.TROPHY -> trophy(s)
        StickerArt.GIFT -> gift(s)
        StickerArt.CAKE -> cake(s)
        StickerArt.LIGHTNING -> lightning(s)
        StickerArt.CLAPPER -> clapper(s)
        StickerArt.SMILE -> smile(s)
        StickerArt.CONFETTI -> confetti(s)
        StickerArt.BURST -> burst(s)
        StickerArt.FLOWER -> flower(s)
        StickerArt.GEM -> gem(s)
        StickerArt.CHECK -> check(s)
    }

    private fun heart(s: StickerPainter) {
        s.fill(
            Path().apply {
                moveTo(50f, 94f)
                cubicTo(20f, 74f, 2f, 56f, 2f, 34f)
                cubicTo(2f, 16f, 15f, 4f, 29f, 4f)
                cubicTo(39f, 4f, 46f, 10f, 50f, 19f)
                cubicTo(54f, 10f, 61f, 4f, 71f, 4f)
                cubicTo(85f, 4f, 98f, 16f, 98f, 34f)
                cubicTo(98f, 56f, 80f, 74f, 50f, 94f)
                close()
            },
            RED,
        )
        s.shine(arc(12f, 12f, 44f, 44f, 195f, 60f), 5f)
    }

    private fun star(s: StickerPainter) {
        s.fill(starPath(50f, 54f, 44f, 20f, 5), YELLOW, soften = 8f)
        s.shine(segment(48f, 21f, 45f, 29f))
    }

    private fun sparkle(s: StickerPainter) {
        s.fill(sparklePath(40f, 58f, 38f), YELLOW)
        s.fill(sparklePath(80f, 22f, 16f), PINK)
        s.fill(circle(84f, 72f, 6f), SKY)
    }

    private fun arrow(s: StickerPainter) {
        s.line(curve(14f, 88f, 14f, 52f, 36f, 32f, 64f, 32f), BLUE, 14f)
        s.fill(poly(95f, 32f, 62f, 6f, 62f, 58f), BLUE, soften = 6f)
    }

    private fun speech(s: StickerPainter) {
        s.fill(union(box(4f, 6f, 96f, 72f, 24f), poly(22f, 64f, 14f, 94f, 46f, 68f)), WHITE, outline = INK)
    }

    private fun thought(s: StickerPainter) {
        val cloud = union(
            circle(30f, 42f, 20f), circle(50f, 30f, 24f), circle(72f, 38f, 22f),
            circle(76f, 58f, 16f), circle(54f, 62f, 18f), circle(32f, 60f, 16f),
            oval(20f, 28f, 84f, 70f),
        )
        s.fill(cloud, WHITE, outline = INK)
        s.fill(circle(21f, 85f, 5.5f), WHITE, outline = INK)
        s.fill(circle(9f, 94f, 3f), WHITE, outline = INK)
    }

    /** A rosette with two ribbons. */
    private fun badge(s: StickerPainter) {
        s.fill(poly(30f, 50f, 48f, 58f, 40f, 97f, 31f, 88f, 20f, 92f), BLUE)
        s.fill(poly(70f, 50f, 52f, 58f, 60f, 97f, 69f, 88f, 80f, 92f), BLUE)
        val scallops = (0 until 16).map { k -> circle(50f + 32f * cosOf(k * 22.5f), 42f + 32f * sinOf(k * 22.5f), 8.5f) }
        s.fill(union(circle(50f, 42f, 33f), *scallops.toTypedArray()), ORANGE)
        s.decor(circle(50f, 42f, 25f), YELLOW)
        s.decor(starPath(50f, 43f, 14f, 6.5f, 5), WHITE)
    }

    private fun partyHat(s: StickerPainter) {
        val cone = poly(50f, 12f, 84f, 86f, 16f, 86f)
        s.fill(cone, PURPLE, soften = 6f)
        s.clipped(cone) { canvas, paint ->
            paint.color = YELLOW
            listOf(50f to 34f, 40f to 54f, 60f to 54f, 30f to 74f, 50f to 72f, 70f to 74f).forEach { (x, y) -> canvas.drawCircle(x, y, 5f, paint) }
        }
        s.fill(box(10f, 80f, 90f, 96f, 8f), PINK)
        s.fill(circle(50f, 12f, 10f), YELLOW)
    }

    private fun balloons(s: StickerPainter) {
        s.line(curve(28f, 63f, 30f, 76f, 44f, 82f, 50f, 95f), INK, 2.5f)
        s.line(curve(72f, 63f, 70f, 76f, 56f, 82f, 50f, 95f), INK, 2.5f)
        s.line(curve(50f, 57f, 47f, 72f, 53f, 82f, 50f, 95f), INK, 2.5f)
        balloon(s, 28f, 36f, RED)
        balloon(s, 72f, 36f, BLUE)
        balloon(s, 50f, 30f, YELLOW)
    }

    private fun balloon(s: StickerPainter, cx: Float, cy: Float, argb: Int) {
        s.fill(union(oval(cx - 17f, cy - 22f, cx + 17f, cy + 21f), poly(cx, cy + 18f, cx + 5f, cy + 27f, cx - 5f, cy + 27f)), argb)
        s.shine(arc(cx - 12f, cy - 16f, cx + 6f, cy + 4f, 195f, 70f))
    }

    private fun crown(s: StickerPainter) {
        s.fill(poly(10f, 34f, 30f, 58f, 50f, 22f, 70f, 58f, 90f, 34f, 84f, 84f, 16f, 84f), YELLOW, soften = 4f)
        listOf(10f to 30f, 50f to 17f, 90f to 30f).forEach { (x, y) -> s.fill(circle(x, y, 6.5f), YELLOW) }
        s.fill(box(12f, 70f, 88f, 90f, 5f), ORANGE)
        s.decor(circle(30f, 80f, 5f), RED)
        s.decor(circle(50f, 80f, 5f), BLUE)
        s.decor(circle(70f, 80f, 5f), GREEN)
    }

    private fun flame(s: StickerPainter) {
        s.fill(
            Path().apply {
                moveTo(50f, 97f)
                cubicTo(24f, 97f, 10f, 80f, 12f, 60f)
                cubicTo(14f, 42f, 28f, 32f, 32f, 12f)
                cubicTo(42f, 22f, 47f, 33f, 47f, 42f)
                cubicTo(54f, 32f, 62f, 18f, 60f, 2f)
                cubicTo(80f, 18f, 90f, 40f, 88f, 62f)
                cubicTo(86f, 82f, 72f, 97f, 50f, 97f)
                close()
            },
            ORANGE,
        )
        s.decor(
            Path().apply {
                moveTo(50f, 92f)
                cubicTo(36f, 92f, 28f, 82f, 30f, 70f)
                cubicTo(32f, 60f, 40f, 54f, 42f, 44f)
                cubicTo(48f, 50f, 52f, 56f, 52f, 62f)
                cubicTo(56f, 56f, 60f, 50f, 60f, 42f)
                cubicTo(68f, 52f, 72f, 62f, 70f, 72f)
                cubicTo(68f, 84f, 60f, 92f, 50f, 92f)
                close()
            },
            YELLOW,
        )
    }

    /** Two beamed notes. */
    private fun musicNote(s: StickerPainter) {
        val heads = union(oval(10f, 68f, 40f, 90f).rotated(-20f, 25f, 79f), oval(58f, 58f, 88f, 80f).rotated(-20f, 73f, 69f))
        val stems = union(box(34f, 22f, 41f, 80f, 2f), box(82f, 12f, 89f, 70f, 2f))
        s.fill(union(heads, stems, poly(34f, 22f, 89f, 10f, 89f, 26f, 34f, 38f)), PURPLE)
        s.shine(arc(14f, 72f, 30f, 86f, 160f, 80f))
    }

    private fun camera(s: StickerPainter) {
        s.fill(box(12f, 18f, 28f, 32f, 3f), RED)
        val body = union(box(4f, 26f, 96f, 86f, 12f), box(32f, 14f, 64f, 32f, 6f))
        s.fill(body, SKY)
        s.decor(box(4f, 44f, 96f, 70f), BLUE)
        s.decor(box(74f, 33f, 88f, 40f, 2.5f), YELLOW)
        s.decor(circle(50f, 57f, 23f), WHITE)
        s.decor(circle(50f, 57f, 17f), INK)
        s.decor(circle(44f, 51f, 4f), WHITE)
    }

    /** A paper plane with a short trail. */
    private fun plane(s: StickerPainter) {
        s.line(segment(8f, 92f, 16f, 84f), SKY, 4.5f)
        s.line(segment(22f, 78f, 28f, 72f), SKY, 4.5f)
        s.fill(poly(40f, 58f, 50f, 86f, 34f, 78f), PURPLE, soften = 4f)
        s.fill(poly(4f, 44f, 96f, 6f, 40f, 58f), SKY, soften = 4f)
        s.fill(poly(40f, 58f, 96f, 6f, 60f, 88f), BLUE, soften = 4f)
    }

    private fun mapPin(s: StickerPainter) {
        s.fill(
            Path().apply {
                moveTo(50f, 97f)
                cubicTo(42f, 85f, 16f, 62f, 16f, 38f)
                cubicTo(16f, 19f, 31f, 4f, 50f, 4f)
                cubicTo(69f, 4f, 84f, 19f, 84f, 38f)
                cubicTo(84f, 62f, 58f, 85f, 50f, 97f)
                close()
            },
            RED,
        )
        s.decor(circle(50f, 38f, 13f), WHITE)
        s.shine(arc(22f, 10f, 58f, 46f, 195f, 55f), 5f)
    }

    private fun sun(s: StickerPainter) {
        for (k in 0 until 12) {
            val angle = k * 30f
            s.line(segment(50f + 33f * cosOf(angle), 50f + 33f * sinOf(angle), 50f + 45f * cosOf(angle), 50f + 45f * sinOf(angle)), ORANGE, 7f)
        }
        s.fill(circle(50f, 50f, 25f), YELLOW)
        s.shine(arc(34f, 34f, 66f, 66f, 200f, 60f), 5f)
    }

    private fun moon(s: StickerPainter) {
        val crescent = Path(circle(46f, 54f, 42f)).apply { op(circle(66f, 40f, 34f), Path.Op.DIFFERENCE) }
        s.fill(crescent, YELLOW)
        s.decor(circle(26f, 62f, 6f), 0x59FF9636)
        s.decor(circle(40f, 82f, 4f), 0x59FF9636)
        s.fill(sparklePath(74f, 42f, 13f), YELLOW)
        s.fill(circle(88f, 18f, 3.5f), YELLOW)
    }

    private fun cloud(s: StickerPainter) {
        s.fill(union(circle(30f, 58f, 20f), circle(52f, 44f, 27f), circle(74f, 56f, 20f), box(10f, 56f, 94f, 80f, 12f)), SKY)
        s.shine(arc(32f, 24f, 72f, 64f, 200f, 70f), 5f)
    }

    private fun rainbow(s: StickerPainter) {
        listOf(RED, ORANGE, YELLOW, GREEN, BLUE).forEachIndexed { band, argb ->
            val r = 42f - 6.5f * band
            s.line(arc(50f - r, 74f - r, 50f + r, 74f + r, 180f, 180f), argb, 6.6f, Paint.Cap.BUTT)
        }
        puff(s, 22f, 78f, 1f)
        puff(s, 78f, 78f, -1f)
    }

    /** A small cloud; [side] 1 is drawn as is, -1 mirrored. */
    private fun puff(s: StickerPainter, cx: Float, cy: Float, side: Float) {
        val a = cx - 19f * side
        val b = cx + 17f * side
        s.fill(
            union(circle(cx - 10f * side, cy + 2f, 9f), circle(cx + side, cy - 5f, 11f), circle(cx + 11f * side, cy + 2f, 9f), box(min(a, b), cy, max(a, b), cy + 12f, 6f)),
            WHITE,
            outline = SKY,
        )
    }

    private fun trophy(s: StickerPainter) {
        s.line(curve(28f, 20f, 6f, 18f, 8f, 50f, 34f, 50f), YELLOW, 6f)
        s.line(curve(72f, 20f, 94f, 18f, 92f, 50f, 66f, 50f), YELLOW, 6f)
        s.fill(
            Path().apply {
                moveTo(24f, 8f)
                lineTo(76f, 8f)
                lineTo(74f, 36f)
                cubicTo(72f, 54f, 62f, 62f, 50f, 62f)
                cubicTo(38f, 62f, 28f, 54f, 26f, 36f)
                close()
            },
            YELLOW,
        )
        s.fill(box(44f, 58f, 56f, 76f, 2f), YELLOW)
        s.fill(box(32f, 72f, 68f, 82f, 3f), ORANGE)
        s.fill(box(24f, 80f, 76f, 94f, 4f), ORANGE)
        s.decor(starPath(50f, 32f, 11f, 5f, 5), WHITE)
        s.shine(segment(31f, 15f, 32f, 34f))
    }

    private fun gift(s: StickerPainter) {
        s.fill(oval(22f, 10f, 50f, 30f).rotated(25f, 36f, 20f), YELLOW)
        s.fill(oval(50f, 10f, 78f, 30f).rotated(-25f, 64f, 20f), YELLOW)
        s.fill(box(12f, 40f, 88f, 94f, 5f), RED)
        s.fill(box(7f, 28f, 93f, 44f, 5f), RED)
        s.decor(box(12f, 44f, 88f, 48f), 0x26000000)
        s.decor(box(44f, 28f, 56f, 94f), YELLOW)
        s.fill(circle(50f, 27f, 7f), ORANGE)
    }

    private fun cake(s: StickerPainter) {
        listOf(30f to BLUE, 50f to GREEN, 70f to PURPLE).forEach { (x, argb) ->
            s.fill(box(x - 3.5f, 27f, x + 3.5f, 48f, 1.5f), argb)
            s.fill(drop(x, 8f, 16f, 11f), ORANGE)
        }
        s.fill(box(4f, 86f, 96f, 96f, 5f), SKY)
        s.fill(box(12f, 46f, 88f, 90f, 7f), YELLOW)
        s.decor(box(12f, 73f, 88f, 78f), 0x99FFFFFF.toInt())
        s.decor(union(box(12f, 46f, 88f, 60f, 7f), circle(22f, 60f, 5f), circle(37f, 62f, 6f), circle(54f, 60f, 5f), circle(72f, 63f, 6f), circle(84f, 59f, 4f)), PINK)
    }

    private fun lightning(s: StickerPainter) {
        s.fill(poly(58f, 6f, 20f, 56f, 46f, 56f, 38f, 94f, 80f, 42f, 54f, 42f, 70f, 6f), YELLOW, soften = 8f)
        s.shine(segment(55f, 15f, 37f, 40f))
    }

    /** A film clapperboard. */
    private fun clapper(s: StickerPainter) {
        val arm = box(8f, 26f, 92f, 40f, 3f).rotated(-14f, 10f, 40f)
        s.fill(arm, INK)
        s.clipped(arm) { canvas, paint ->
            canvas.rotate(-14f, 10f, 40f)
            stripes(canvas, paint, 8f, 26f, 92f, 40f)
        }
        val body = box(8f, 44f, 92f, 92f, 6f)
        s.fill(body, INK)
        s.clipped(Path(body).apply { op(box(8f, 44f, 92f, 57f), Path.Op.INTERSECT) }) { canvas, paint -> stripes(canvas, paint, 8f, 44f, 92f, 57f) }
        s.decorLine(segment(18f, 70f, 82f, 70f), 0x59FFFFFF, 2f)
        s.decorLine(segment(18f, 80f, 82f, 80f), 0x59FFFFFF, 2f)
    }

    private fun stripes(canvas: Canvas, paint: Paint, left: Float, top: Float, right: Float, bottom: Float) {
        paint.color = WHITE
        val slant = (bottom - top) * 0.6f
        var x = left - slant
        while (x < right + slant) {
            canvas.drawPath(poly(x + slant, top, x + slant + 8f, top, x + 8f, bottom, x, bottom), paint)
            x += 18f
        }
    }

    private fun smile(s: StickerPainter) {
        s.fill(circle(50f, 50f, 46f), YELLOW)
        s.decor(oval(31f, 30f, 41f, 46f), INK)
        s.decor(oval(59f, 30f, 69f, 46f), INK)
        s.decorLine(arc(26f, 30f, 74f, 76f, 25f, 130f), INK, 6f)
        s.decor(circle(24f, 60f, 6f), 0x80FF8FC7.toInt())
        s.decor(circle(76f, 60f, 6f), 0x80FF8FC7.toInt())
    }

    private fun confetti(s: StickerPainter) {
        s.fill(box(12f, 18f, 30f, 26f, 2f).rotated(30f, 21f, 22f), RED)
        s.fill(circle(50f, 12f, 6f), YELLOW)
        s.fill(box(70f, 16f, 88f, 24f, 2f).rotated(-35f, 79f, 20f), BLUE)
        s.line(Path().apply { moveTo(12f, 46f); cubicTo(17f, 38f, 22f, 54f, 27f, 46f); cubicTo(32f, 38f, 37f, 54f, 42f, 46f) }, GREEN, 5f)
        s.fill(circle(64f, 42f, 6f), PINK)
        s.fill(poly(84f, 46f, 94f, 62f, 76f, 62f).rotated(15f, 85f, 56f), ORANGE)
        s.line(circle(52f, 62f, 6f), PURPLE, 3.5f)
        s.fill(box(8f, 76f, 26f, 84f, 2f).rotated(55f, 17f, 80f), PURPLE)
        s.fill(circle(46f, 80f, 5f), BLUE)
        s.fill(box(62f, 80f, 80f, 88f, 2f).rotated(20f, 71f, 84f), YELLOW)
    }

    private fun burst(s: StickerPainter) {
        s.fill(starPath(50f, 50f, 46f, 33f, 12), RED, soften = 3f)
        s.decor(starPath(50f, 50f, 31f, 21f, 12, startDegrees = -75f), YELLOW)
    }

    private fun flower(s: StickerPainter) {
        s.line(curve(50f, 56f, 50f, 72f, 46f, 84f, 48f, 96f), GREEN, 6f)
        s.fill(
            Path().apply {
                moveTo(49f, 82f)
                cubicTo(56f, 68f, 68f, 66f, 76f, 68f)
                cubicTo(70f, 78f, 60f, 84f, 49f, 82f)
                close()
            },
            GREEN,
        )
        val petals = (0 until 5).map { k -> circle(50f + 21f * cosOf(-90f + 72f * k), 38f + 21f * sinOf(-90f + 72f * k), 16f) }
        s.fill(union(*petals.toTypedArray()), PINK)
        s.decor(circle(50f, 38f, 12f), YELLOW)
    }

    private fun gem(s: StickerPainter) {
        s.fill(poly(26f, 14f, 74f, 14f, 94f, 38f, 50f, 94f, 6f, 38f), BLUE, soften = 4f)
        s.decor(poly(6f, 38f, 26f, 14f, 34f, 38f), SKY)
        s.decor(poly(26f, 14f, 50f, 14f, 34f, 38f), 0x99FFFFFF.toInt())
        s.decor(poly(50f, 14f, 66f, 38f, 34f, 38f), SKY)
        s.decor(poly(50f, 14f, 74f, 14f, 66f, 38f), 0x59FFFFFF)
        s.decor(poly(74f, 14f, 94f, 38f, 66f, 38f), SKY)
        s.decor(poly(34f, 38f, 66f, 38f, 50f, 94f), SKY)
    }

    private fun check(s: StickerPainter) {
        s.fill(circle(50f, 50f, 46f), GREEN)
        s.decorLine(Path().apply { moveTo(28f, 52f); lineTo(44f, 68f); lineTo(74f, 36f) }, WHITE, 10f)
    }

    private fun cosOf(degrees: Float) = cos(Math.toRadians(degrees.toDouble())).toFloat()

    private fun sinOf(degrees: Float) = sin(Math.toRadians(degrees.toDouble())).toFloat()

    private fun circle(cx: Float, cy: Float, r: Float) = Path().apply { addCircle(cx, cy, r, Path.Direction.CW) }

    private fun oval(left: Float, top: Float, right: Float, bottom: Float) = Path().apply { addOval(RectF(left, top, right, bottom), Path.Direction.CW) }

    private fun box(left: Float, top: Float, right: Float, bottom: Float, radius: Float = 0f) =
        Path().apply { addRoundRect(RectF(left, top, right, bottom), radius, radius, Path.Direction.CW) }

    private fun poly(vararg xy: Float) = Path().apply {
        moveTo(xy[0], xy[1])
        for (i in 2 until xy.size step 2) lineTo(xy[i], xy[i + 1])
        close()
    }

    private fun segment(x0: Float, y0: Float, x1: Float, y1: Float) = Path().apply {
        moveTo(x0, y0)
        lineTo(x1, y1)
    }

    private fun curve(x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) = Path().apply {
        moveTo(x0, y0)
        cubicTo(x1, y1, x2, y2, x3, y3)
    }

    private fun arc(left: Float, top: Float, right: Float, bottom: Float, startDegrees: Float, sweepDegrees: Float) =
        Path().apply { addArc(RectF(left, top, right, bottom), startDegrees, sweepDegrees) }

    private fun union(vararg paths: Path) = Path().apply { paths.forEach { op(it, Path.Op.UNION) } }

    private fun Path.rotated(degrees: Float, px: Float, py: Float) = Path(this).apply { transform(Matrix().apply { setRotate(degrees, px, py) }) }

    /** A star of [points] points between radii [outer] and [inner], its first point at [startDegrees]. */
    private fun starPath(cx: Float, cy: Float, outer: Float, inner: Float, points: Int, startDegrees: Float = -90f) = Path().apply {
        for (corner in 0 until points * 2) {
            val radius = if (corner % 2 == 0) outer else inner
            val angle = startDegrees + corner * 180f / points
            val x = cx + radius * cosOf(angle)
            val y = cy + radius * sinOf(angle)
            if (corner == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }

    /** A four-point sparkle of radius [r]. */
    private fun sparklePath(cx: Float, cy: Float, r: Float) = Path().apply {
        val k = r * 0.2f
        moveTo(cx, cy - r)
        quadTo(cx + k, cy - k, cx + r, cy)
        quadTo(cx + k, cy + k, cx, cy + r)
        quadTo(cx - k, cy + k, cx - r, cy)
        quadTo(cx - k, cy - k, cx, cy - r)
        close()
    }

    /** A drop pointing up, [height] tall and [width] wide, its point at [top]. */
    private fun drop(cx: Float, top: Float, height: Float, width: Float) = Path().apply {
        moveTo(cx, top)
        cubicTo(cx + width / 2, top + height * 0.45f, cx + width / 2, top + height, cx, top + height)
        cubicTo(cx - width / 2, top + height, cx - width / 2, top + height * 0.45f, cx, top)
        close()
    }
}
