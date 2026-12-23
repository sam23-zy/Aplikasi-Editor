package com.frameflow.studio.feature.editor.effects

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.designsystem.theme.FfColors
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.EffectKind
import kotlin.math.PI
import kotlin.math.sin

/**
 * An effect as a small picture, in the theme's greys: a frame of the clip in a dark tone with the
 * effect's mark on it. It is decoration; the tile's name says what it is.
 */
@Composable
internal fun EffectGlyph(kind: EffectKind, modifier: Modifier = Modifier) {
    val colors = FrameflowTheme.colors
    val tones = remember(colors) { Tones.of(colors) }
    Canvas(modifier) {
        drawRect(tones.frame)
        drawMark(kind, tones)
    }
}

/** The theme's colours a glyph is drawn in. */
private class Tones(val frame: Color, val light: Color, val mark: Color, val dark: Color) {
    val clear: Color get() = light.copy(alpha = 0f)

    companion object {
        fun of(colors: FfColors) = Tones(frame = colors.surface3, light = colors.textTertiary, mark = colors.textPrimary, dark = colors.canvas)
    }
}

private fun DrawScope.drawMark(kind: EffectKind, t: Tones) {
    val w = size.width
    val h = size.height
    when (kind) {
        // Two soft shapes, out of focus.
        EffectKind.BLUR -> {
            drawCircle(Brush.radialGradient(listOf(t.light, t.clear), Offset(w * 0.4f, h / 2), h * 0.55f), h * 0.55f, Offset(w * 0.4f, h / 2))
            drawCircle(Brush.radialGradient(listOf(t.mark.copy(alpha = 0.55f), t.clear), Offset(w * 0.64f, h * 0.46f), h * 0.4f), h * 0.4f, Offset(w * 0.64f, h * 0.46f))
        }
        // A bright point with a halo.
        EffectKind.GLOW -> {
            drawCircle(Brush.radialGradient(listOf(t.mark.copy(alpha = 0.6f), t.clear), center, h * 0.62f), h * 0.62f)
            drawCircle(t.mark, h * 0.13f)
        }
        // Bands of the picture shifted sideways.
        EffectKind.GLITCH -> {
            drawRect(t.light, Offset(w * 0.12f, h * 0.16f), Size(w * 0.55f, h * 0.18f))
            drawRect(t.mark.copy(alpha = 0.85f), Offset(w * 0.32f, h * 0.42f), Size(w * 0.56f, h * 0.14f))
            drawRect(t.light, Offset(w * 0.06f, h * 0.64f), Size(w * 0.48f, h * 0.18f))
        }
        // Scan lines and a tracking band.
        EffectKind.VHS -> {
            drawRect(t.light.copy(alpha = 0.7f), Offset(0f, h * 0.6f), Size(w, h * 0.14f))
            val step = 3.dp.toPx()
            var y = step / 2
            while (y < h) {
                drawLine(t.dark.copy(alpha = 0.55f), Offset(0f, y), Offset(w, y), 1.dp.toPx())
                y += step
            }
        }
        // A frame on a strip, with its sprocket holes.
        EffectKind.FILM -> {
            drawRect(t.dark)
            drawRect(t.light, Offset(w * 0.1f, h * 0.24f), Size(w * 0.8f, h * 0.52f))
            val hole = Size(3.dp.toPx(), 3.dp.toPx())
            val step = 7.dp.toPx()
            var x = step / 2
            while (x + hole.width < w) {
                drawRect(t.light.copy(alpha = 0.8f), Offset(x, h * 0.06f), hole)
                drawRect(t.light.copy(alpha = 0.8f), Offset(x, h * 0.94f - hole.height), hole)
                x += step
            }
        }
        // A setting sun cut by stripes.
        EffectKind.RETRO -> {
            val radius = h * 0.42f
            val middle = Offset(w / 2, h * 0.92f)
            drawArc(t.light, 180f, 180f, useCenter = true, topLeft = middle - Offset(radius, radius), size = Size(radius * 2, radius * 2))
            for ((share, width) in listOf(0.66f to 1.5f, 0.76f to 2f, 0.86f to 2.5f)) {
                drawLine(t.frame, Offset(0f, h * share), Offset(w, h * share), width.dp.toPx())
            }
        }
        // Warm light spilling in from a corner.
        EffectKind.LIGHT_LEAK -> {
            drawRect(Brush.linearGradient(0f to t.mark.copy(alpha = 0.8f), 0.55f to t.clear, start = Offset.Zero, end = Offset(w, h)))
            drawRect(Brush.linearGradient(0f to t.light.copy(alpha = 0.6f), 0.4f to t.clear, start = Offset(w, h), end = Offset.Zero))
        }
        // The picture and its shaken copies.
        EffectKind.SHAKE -> {
            val part = Size(w * 0.46f, h * 0.52f)
            val origin = center - Offset(part.width / 2, part.height / 2)
            val stroke = Stroke(1.5.dp.toPx())
            val shift = 3.dp.toPx()
            drawRect(t.light.copy(alpha = 0.5f), origin - Offset(shift, shift * 0.6f), part, style = stroke)
            drawRect(t.light.copy(alpha = 0.5f), origin + Offset(shift, shift * 0.6f), part, style = stroke)
            drawRect(t.mark, origin, part, style = stroke)
        }
        // Rippled lines.
        EffectKind.WAVE -> {
            wave(h * 0.38f, t.mark)
            wave(h * 0.64f, t.light)
        }
        // Grain on one side, smooth on the other.
        EffectKind.NOISE_REDUCTION -> {
            drawRect(t.light.copy(alpha = 0.35f), Offset(w / 2, 0f), Size(w / 2, h))
            val dot = 0.9.dp.toPx()
            val step = 4.dp.toPx()
            var row = 0
            var y = step / 2
            while (y < h) {
                var column = 0
                var x = step / 2
                while (x < w / 2 - dot) {
                    val jitter = ((row * 37 + column * 91) % 7) / 7f - 0.5f
                    drawCircle(t.light, dot, Offset(x + jitter * step * 0.6f, y - jitter * step * 0.4f))
                    x += step
                    column++
                }
                y += step
                row++
            }
            drawLine(t.dark, Offset(w / 2, 0f), Offset(w / 2, h), 1.dp.toPx())
        }
    }
}

/** A line rippling across the frame at height [y]. */
private fun DrawScope.wave(y: Float, color: Color) {
    val amplitude = size.height * 0.12f
    val path = Path()
    val steps = WAVE_STEPS
    for (i in 0..steps) {
        val x = size.width * i / steps
        val at = y + amplitude * sin(2 * PI * WAVE_PERIODS * i / steps).toFloat()
        if (i == 0) path.moveTo(x, at) else path.lineTo(x, at)
    }
    drawPath(path, color, style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round))
}

private const val WAVE_STEPS = 32
private const val WAVE_PERIODS = 1.5
